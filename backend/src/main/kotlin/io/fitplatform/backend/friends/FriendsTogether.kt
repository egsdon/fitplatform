package io.fitplatform.backend.friends

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.rank.RunnerPoints
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.friends.CheeredRunDto
import io.fitplatform.contracts.api.friends.CrewChoiceDto
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.friends.CrewMemberDto
import io.fitplatform.contracts.api.friends.FriendRunDto
import io.fitplatform.contracts.api.friends.RivalDto
import io.fitplatform.contracts.rank.Challenges
import io.fitplatform.contracts.rank.PointRun
import java.time.Clock
import java.util.UUID
import kotlin.math.ceil
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

private fun missing(what: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found")

/** The one friend someone wants to beat. */
@Service
class Rivals(private val jdbc: JdbcClient, private val friends: FriendRepository, private val points: RunnerPoints, private val clock: Clock) {
    fun of(userId: UUID): RivalDto? {
        val id = jdbc.sql("select rival_id from rival where user_id = :u").param("u", userId).query { rs, _ -> rs.uuid("rival_id") }.optional().orElse(null) ?: return null
        val weeks = points.finished(userId, RivalDto.WEEKS).zip(points.finished(id, RivalDto.WEEKS))
        return RivalDto(id.toString(), friends.name(id), points.of(id).week, points.of(userId).week, weeks.count { (you, they) -> you > they }, weeks.count { (you, they) -> you < they })
    }

    fun pick(userId: UUID, rival: UUID?) {
        if (rival == null) {
            jdbc.sql("delete from rival where user_id = :u").param("u", userId).update()
            return
        }
        // From the friendship itself, so that someone who isn't a friend can't be picked.
        val picked = jdbc.sql(
            """
            insert into rival (user_id, rival_id, since) select user_id, friend_id, :now from friendship where user_id = :u and friend_id = :r
            on conflict (user_id) do update set rival_id = excluded.rival_id, since = excluded.since
            """,
        ).param("u", userId).param("r", rival).param("now", clock.instant().toKotlinInstant().toOffsetDateTime()).update()
        if (picked == 0) throw missing("Friend")
    }
}

/** Friends' last runs, of those who share them, and cheers for them. */
@Service
class FriendRuns(private val jdbc: JdbcClient, private val clock: Clock) {
    private fun from(): Instant = clock.instant().toKotlinInstant() - LOOKS_BACK

    fun shares(userId: UUID): Boolean =
        jdbc.sql("select share_runs from user_profile where user_id = :u").param("u", userId).query(Boolean::class.java).optional().orElse(false)

    fun share(userId: UUID, on: Boolean) {
        jdbc.sql("update user_profile set share_runs = :on where user_id = :u").param("on", on).param("u", userId).update()
    }

    fun of(userId: UUID): List<FriendRunDto> = jdbc.sql(
        """
        select a.id, p.display_name, a.start_at, a.utc_offset_s, a.distance_m, a.moving_s,
               (select count(*) from cheer c where c.activity_id = a.id) as cheers,
               exists (select 1 from cheer c where c.activity_id = a.id and c.user_id = :u) as cheered
        $SEEN order by a.start_at desc limit :most
        """,
    ).param("u", userId).param("from", from().toOffsetDateTime()).param("most", MOST).query { rs, _ ->
        FriendRunDto(
            rs.uuid("id").toString(), rs.getString("display_name"), rs.instant("start_at"), rs.getObject("utc_offset_s") as Int?,
            rs.getObject("distance_m") as Double?, rs.getObject("moving_s") as Double?, rs.getInt("cheers"), rs.getBoolean("cheered"),
        )
    }.list()

    /** The runner's own runs that people who are still friends cheered. */
    fun cheered(userId: UUID): List<CheeredRunDto> = jdbc.sql(
        """
        select a.id, a.start_at, a.utc_offset_s, a.distance_m, p.display_name
        from activity a join cheer c on c.activity_id = a.id join friendship f on f.user_id = a.user_id and f.friend_id = c.user_id
        join user_profile p on p.user_id = c.user_id
        where a.user_id = :u and a.deleted_at is null and a.start_at >= :from order by a.start_at desc, c.at
        """,
    ).param("u", userId).param("from", from().toOffsetDateTime()).query { rs, _ ->
        CheeredRunDto(rs.uuid("id").toString(), rs.instant("start_at"), rs.getObject("utc_offset_s") as Int?, rs.getObject("distance_m") as Double?, listOf(rs.getString("display_name")))
    }.list().groupBy { it.id }.values.map { same -> same.first().copy(names = same.flatMap { it.names }) }

    fun cheer(userId: UUID, activity: UUID, on: Boolean) {
        val seen = jdbc.sql("select 1 $SEEN and a.id = :a").param("u", userId).param("from", from().toOffsetDateTime()).param("a", activity).query(Int::class.java).optional().isPresent
        if (!seen) throw missing("Run")
        if (on) {
            jdbc.sql("insert into cheer (activity_id, user_id, at) values (:a, :u, :now) on conflict do nothing")
                .param("a", activity).param("u", userId).param("now", clock.instant().toKotlinInstant().toOffsetDateTime()).update()
        } else {
            jdbc.sql("delete from cheer where activity_id = :a and user_id = :u").param("a", activity).param("u", userId).update()
        }
    }

    private companion object {
        val LOOKS_BACK = 14.days
        const val MOST = 20

        /** The runs :u may see. */
        const val SEEN = """
            from activity a join friendship f on f.friend_id = a.user_id and f.user_id = :u join user_profile p on p.user_id = a.user_id
            where p.share_runs and a.sport = 'RUNNING' and a.deleted_at is null and a.start_at >= :from
        """
    }
}

/** A few runners with one distance to run together each week, Monday to Sunday. */
@Service
class Crews(private val jdbc: JdbcClient, private val points: RunnerPoints, private val clock: Clock) {
    private data class Week(val done: Double, val usual: Double)

    fun of(userId: UUID): CrewDto? {
        val (id, name) = jdbc.sql("select c.id, c.name from crew c join crew_member m on m.crew_id = c.id where m.user_id = :u")
            .param("u", userId).query { rs, _ -> rs.uuid("id") to rs.getString("name") }.optional().orElse(null) ?: return null
        val members = jdbc.sql("select m.user_id, p.display_name from crew_member m join user_profile p on p.user_id = m.user_id where m.crew_id = :c order by m.joined_at")
            .param("c", id).query { rs, _ -> rs.uuid("user_id") to rs.getString("display_name") }.list()
        val weeks = members.map { (who, _) -> week(who) }
        return CrewDto(
            id.toString(), name, goal(weeks.map { it.usual }), weeks.sumOf { it.done },
            members.zip(weeks) { (who, called), w -> CrewMemberDto(called, w.done, you = who == userId) }.sortedByDescending { it.doneM },
        )
    }

    /** Friends' crews with room. */
    fun open(userId: UUID): List<CrewChoiceDto> = jdbc.sql(
        """
        select c.id, c.name, (select count(*) from crew_member n where n.crew_id = c.id) as runners from crew c
        where exists (select 1 from crew_member m join friendship f on f.friend_id = m.user_id where m.crew_id = c.id and f.user_id = :u) order by c.name, c.id
        """,
    ).param("u", userId).query { rs, _ -> CrewChoiceDto(rs.uuid("id").toString(), rs.getString("name"), rs.getInt("runners")) }.list().filter { it.runners < CrewDto.MOST }

    @Transactional
    fun start(userId: UUID, name: String) {
        val plain = name.trim()
        if (plain.isEmpty()) throw ApiException.validation(listOf(FieldError("name", "REQUIRED", "Give it a name")))
        if (plain.length > CrewDto.MAX_NAME) throw ApiException.validation(listOf(FieldError("name", "TOO_LONG", "Use at most ${CrewDto.MAX_NAME} characters")))
        leave(userId)
        val id = UUID.randomUUID()
        jdbc.sql("insert into crew (id, name, created_at) values (:c, :n, :now)").param("c", id).param("n", plain).param("now", now()).update()
        enter(userId, id)
    }

    @Transactional
    fun join(userId: UUID, crew: UUID) {
        // Held until this is done, so that two at once can't both take the last place.
        jdbc.sql("select id from crew where id = :c for update").param("c", crew).query { rs, _ -> rs.uuid("id") }.optional().orElseThrow { missing("Crew") }
        if (open(userId).none { it.id == crew.toString() }) throw missing("Crew")
        leave(userId, except = crew)
        enter(userId, crew)
    }

    /** The last one out takes the crew along. */
    @Transactional
    fun leave(userId: UUID, except: UUID? = null) {
        val from = jdbc.sql("delete from crew_member where user_id = :u returning crew_id").param("u", userId).query { rs, _ -> rs.uuid("crew_id") }.optional().orElse(null) ?: return
        if (from != except) jdbc.sql("delete from crew c where c.id = :c and not exists (select 1 from crew_member m where m.crew_id = c.id)").param("c", from).update()
    }

    private fun enter(userId: UUID, crew: UUID) {
        jdbc.sql("insert into crew_member (user_id, crew_id, joined_at) values (:u, :c, :now)").param("u", userId).param("c", crew).param("now", now()).update()
    }

    private fun now() = clock.instant().toKotlinInstant().toOffsetDateTime()

    /** What someone ran since Monday, and in a usual week of the [WEEKS] before, by their own clock. */
    private fun week(userId: UUID): Week {
        val zone = points.zone(userId)
        val monday = Challenges.monday(clock.instant().toKotlinInstant().toLocalDateTime(zone).date)
        val start = monday.atStartOfDayIn(zone)
        val runs = jdbc.sql(
            """
            select start_at, distance_m from activity where user_id = :u and sport = 'RUNNING' and deleted_at is null and start_at >= :from
            and distance_m is not null and coalesce(avg_speed_mps, 0) <= :fastest
            """,
        ).param("u", userId).param("from", monday.minus(DatePeriod(days = WEEKS * 7)).atStartOfDayIn(zone).toOffsetDateTime()).param("fastest", PointRun.FASTEST_MPS)
            .query { rs, _ -> rs.instant("start_at") to rs.getDouble("distance_m") }.list()
        val (now, before) = runs.partition { it.first >= start }
        return Week(now.sumOf { it.second }, before.sumOf { it.second } / WEEKS)
    }

    companion object {
        private const val WEEKS = 4

        /** What someone who hasn't run lately brings to the goal. */
        private const val LEAST = 5_000.0

        /** A little more than everyone's usual week together, in whole kilometres. */
        fun goal(usual: List<Double>): Double = ceil(usual.sumOf { it.coerceAtLeast(LEAST) } * 1.05 / 1000) * 1000
    }
}
