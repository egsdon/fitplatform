package io.streethold.backend.friends

import io.streethold.backend.account.ProfilePhotos
import io.streethold.backend.activity.ActivityMetrics
import io.streethold.backend.activity.ActivityRepository
import io.streethold.backend.admin.Switch
import io.streethold.backend.admin.Switches
import io.streethold.backend.common.ApiException
import io.streethold.backend.common.instant
import io.streethold.backend.common.toOffsetDateTime
import io.streethold.backend.common.uuid
import io.streethold.backend.plus.PlusService
import io.streethold.backend.rank.RunnerPoints
import io.streethold.backend.safety.Decent
import io.streethold.backend.streets.Doorstep
import io.streethold.contracts.api.account.Terms
import io.streethold.contracts.api.activity.StreamMetric
import io.streethold.contracts.api.error.ErrorCodes
import io.streethold.contracts.api.error.FieldError
import io.streethold.contracts.api.friends.CheeredRunDto
import io.streethold.contracts.api.friends.CrewChoiceDto
import io.streethold.contracts.api.friends.CrewDto
import io.streethold.contracts.api.friends.CrewMemberDto
import io.streethold.contracts.api.friends.FriendRunDto
import io.streethold.contracts.api.friends.GhostDto
import io.streethold.contracts.api.friends.ReplayDto
import io.streethold.contracts.api.friends.ReplaysDto
import io.streethold.contracts.api.friends.RivalDto
import io.streethold.contracts.api.friends.RunCommentDto
import io.streethold.contracts.api.friends.TrackDto
import io.streethold.contracts.rank.PointRun
import io.streethold.contracts.rank.Points
import java.time.Clock
import java.util.UUID
import kotlin.math.ceil
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

internal fun missing(what: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found")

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

/** The last runs of those someone follows, as far as each lets them be seen, and cheers for them. */
@Service
class FriendRuns(private val jdbc: JdbcClient, private val activities: ActivityRepository, private val plus: PlusService, private val switches: Switches, private val clock: Clock, private val events: ApplicationEventPublisher) {
    private fun from(): Instant = clock.instant().toKotlinInstant() - LOOKS_BACK

    fun shares(userId: UUID): Boolean =
        jdbc.sql("select runs_for <> 'ME' from user_profile where user_id = :u").param("u", userId).query(Boolean::class.java).optional().orElse(false)

    /** Whether friends can race them too. */
    fun racing(userId: UUID): Boolean =
        jdbc.sql("select runs_for <> 'ME' and share_routes from user_profile where user_id = :u").param("u", userId).query(Boolean::class.java).optional().orElse(false)

    /** Runs no one sees can't be raced. */
    fun share(userId: UUID, on: Boolean, racing: Boolean?) {
        jdbc.sql("update user_profile set runs_for = case when not :on then 'ME' when runs_for = 'ME' then 'FOLLOWERS' else runs_for end, share_routes = :on and coalesce(cast(:racing as boolean), share_routes) where user_id = :u")
            .param("on", on).param("racing", racing).param("u", userId).update()
    }

    /** The days each of [runners] ran this week, 1 for Monday, by the clock their points go by; without those who don't let [userId] see their runs. */
    fun days(userId: UUID, runners: List<UUID>): Map<UUID, List<Int>> {
        val now = clock.instant().toKotlinInstant()
        return jdbc.sql(
            """
            select p.user_id, p.timezone, a.start_at, a.utc_offset_s from user_profile p
            left join activity a on a.user_id = p.user_id and a.sport = 'RUNNING' and a.deleted_at is null and a.start_at >= :from and (a.user_id = :u or not a.hidden)
            where p.user_id in (:runners) and (p.user_id = :u or p.runs_for = 'EVERYONE'
              or p.runs_for = 'FOLLOWERS' and exists (select 1 from follow f where f.user_id = :u and f.followed_id = p.user_id and f.accepted))
            """,
        ).param("u", userId).param("runners", runners).param("from", (now - 9.days).toOffsetDateTime()).query { rs, _ ->
            val zone = runCatching { TimeZone.of(rs.getString("timezone")) }.getOrDefault(TimeZone.UTC)
            val at = rs.getObject("start_at")?.let { rs.instant("start_at") }
            val clock = (rs.getObject("utc_offset_s") as Int?)?.let { UtcOffset(seconds = it).asTimeZone() } ?: zone
            val monday = Points.monday(now.toLocalDateTime(zone).date)
            rs.uuid("user_id") to at?.toLocalDateTime(clock)?.date?.takeIf { it in monday..monday.plus(DatePeriod(days = 6)) }?.dayOfWeek?.isoDayNumber
        }.list().groupBy({ it.first }, { it.second }).mapValues { (_, days) -> days.filterNotNull().distinct().sorted() }
    }

    /** Of everyone [userId] follows. */
    fun of(userId: UUID): List<FriendRunDto> = seen(userId, runner = null)

    /** Of [runner] alone, whom [userId] may not follow. */
    fun by(runner: UUID, userId: UUID): List<FriendRunDto> = seen(userId, runner)

    private fun seen(userId: UUID, runner: UUID?): List<FriendRunDto> = read(userId, runner).let { runs ->
        val said = comments(userId, runs.map { it.id })
        runs.map { it.copy(comments = said[it.id].orEmpty()) }
    }

    private fun read(userId: UUID, runner: UUID?): List<FriendRunDto> = jdbc.sql(
        """
        select a.id, a.user_id, p.display_name, ${ProfilePhotos.SHOWN}, a.start_at, a.utc_offset_s, a.distance_m, a.moving_s,
               (select count(*) from cheer c where c.activity_id = a.id) as cheers,
               exists (select 1 from cheer c where c.activity_id = a.id and c.user_id = :u) as cheered,
               $RACED and a.start_lat is not null and a.distance_m >= ${GhostDto.LEAST_M} as can_race,
               case when $MAPPED then a.polyline end as line, p.door
        $SEEN and ${if (runner == null) FOLLOWED else "a.user_id = :runner"} order by a.start_at desc limit :most
        """,
    ).param("runner", runner, java.sql.Types.OTHER).param("u", userId).param("from", from().toOffsetDateTime()).param("most", MOST).query { rs, _ ->
        FriendRunDto(
            rs.uuid("id").toString(), rs.getString("display_name"), rs.instant("start_at"), rs.getObject("utc_offset_s") as Int?,
            rs.getObject("distance_m") as Double?, rs.getObject("moving_s") as Double?, rs.getInt("cheers"), rs.getBoolean("cheered"), canRace = rs.getBoolean("can_race"), by = rs.uuid("user_id").toString(), photo = rs.getString("photo_key")?.let(ProfilePhotos::tag),
            line = rs.getString("line")?.let { Ghosts.line(rs.uuid("door"), it) },
        )
    }.list()

    /** What was written under these runs: under one's own everything, under others' the runner's words, one's own and those of people one follows. */
    private fun comments(userId: UUID, runs: List<String>): Map<String, List<RunCommentDto>> = if (runs.isEmpty()) emptyMap() else jdbc.sql(
        """
        select c.id, c.activity_id, c.user_id, c.text, p.display_name
        from run_comment c join activity a on a.id = c.activity_id join user_profile p on p.user_id = c.user_id
        where c.activity_id in (:runs) and (:u = a.user_id or c.user_id in (:u, a.user_id) or exists (select 1 from follow f where f.user_id = :u and f.followed_id = c.user_id and f.accepted))
          and not exists (select 1 from user_block b where (b.user_id = :u and b.blocked_id = c.user_id) or (b.user_id = c.user_id and b.blocked_id = :u))
        order by c.at, c.id
        """,
    ).param("runs", runs.map(UUID::fromString)).param("u", userId).query { rs, _ ->
        rs.uuid("activity_id").toString() to RunCommentDto(rs.uuid("id").toString(), rs.getString("display_name"), rs.getString("text"), you = rs.uuid("user_id") == userId, by = rs.uuid("user_id").toString())
    }.list().groupBy({ it.first }, { it.second })

    /** The runner's own runs that others cheered or wrote about. */
    fun cheered(userId: UUID): List<CheeredRunDto> {
        val runs = jdbc.sql(
            """
            select a.id, a.start_at, a.utc_offset_s, a.distance_m from activity a
            where a.user_id = :u and a.deleted_at is null and a.start_at >= :from
              and (exists (select 1 from cheer c where c.activity_id = a.id) or exists (select 1 from run_comment c where c.activity_id = a.id))
            order by a.start_at desc
            """,
        ).param("u", userId).param("from", from().toOffsetDateTime()).query { rs, _ ->
            CheeredRunDto(rs.uuid("id").toString(), rs.instant("start_at"), rs.getObject("utc_offset_s") as Int?, rs.getObject("distance_m") as Double?, emptyList())
        }.list()
        val names = cheers(userId)
        val said = comments(userId, runs.map { it.id })
        return runs.map { it.copy(names = names[it.id].orEmpty(), comments = said[it.id].orEmpty()) }.filter { it.names.isNotEmpty() || it.comments.isNotEmpty() }
    }

    private fun cheers(userId: UUID): Map<String, List<String>> = jdbc.sql(
        """
        select a.id, p.display_name
        from activity a join cheer c on c.activity_id = a.id
        join user_profile p on p.user_id = c.user_id
        where a.user_id = :u and a.deleted_at is null and a.start_at >= :from order by c.at
        """,
    ).param("u", userId).param("from", from().toOffsetDateTime()).query { rs, _ ->
        rs.uuid("id").toString() to rs.getString("display_name")
    }.list().groupBy({ it.first }, { it.second })

    fun cheer(userId: UUID, activity: UUID, on: Boolean) {
        if (!sees(userId, activity)) throw missing("Run")
        if (on) {
            val new = jdbc.sql("insert into cheer (activity_id, user_id, at) values (:a, :u, :now) on conflict do nothing")
                .param("a", activity).param("u", userId).param("now", clock.instant().toKotlinInstant().toOffsetDateTime()).update()
            if (new > 0) events.publishEvent(Noticed(runner(activity)))
        } else {
            jdbc.sql("delete from cheer where activity_id = :a and user_id = :u").param("a", activity).param("u", userId).update()
        }
    }

    private fun sees(userId: UUID, activity: UUID): Boolean =
        jdbc.sql("select 1 $SEEN and a.id = :a").param("u", userId).param("from", from().toOffsetDateTime()).param("a", activity).query(Int::class.java).optional().isPresent

    /** Under a friend's run, or an answer under one's own. */
    @Transactional
    fun say(userId: UUID, activity: UUID, text: String) {
        val own = jdbc.sql("select 1 from activity where id = :a and user_id = :u and deleted_at is null").param("a", activity).param("u", userId).query(Int::class.java).optional().isPresent
        if (!own && !sees(userId, activity)) throw missing("Run")
        if (switches.of(Switch.COMMENTS) == false) throw ApiException.validation(listOf(FieldError("text", "OFF", "Comments are turned off for now")))
        val plain = text.replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim()
        if (plain.isEmpty()) throw ApiException.validation(listOf(FieldError("text", "REQUIRED", "Write a few words")))
        if (plain.length > RunCommentDto.MAX_LENGTH) throw ApiException.validation(listOf(FieldError("text", "TOO_LONG", "Use at most ${RunCommentDto.MAX_LENGTH} characters")))
        Decent.check(plain, "text")
        val said = jdbc.sql("select count(*) from run_comment where activity_id = :a and user_id = :u").param("a", activity).param("u", userId).query(Int::class.java).single()
        if (said >= EACH) throw ApiException.validation(listOf(FieldError("text", "TOO_MANY", "That's enough under one run")))
        jdbc.sql("insert into run_comment (id, activity_id, user_id, text, at) values (:c, :a, :u, :t, :now)")
            .param("c", UUID.randomUUID()).param("a", activity).param("u", userId).param("t", plain).param("now", clock.instant().toKotlinInstant().toOffsetDateTime()).update()
        val others = if (own) jdbc.sql("select distinct user_id from run_comment where activity_id = :a and user_id <> :u").param("a", activity).param("u", userId).query { rs, _ -> rs.uuid("user_id") }.list() else listOf(runner(activity))
        others.forEach { events.publishEvent(Noticed(it)) }
    }

    private fun runner(activity: UUID): UUID = jdbc.sql("select user_id from activity where id = :a").param("a", activity).query { rs, _ -> rs.uuid("user_id") }.single()

    /** One's own words, or anyone's under one's own run. */
    fun unsay(userId: UUID, comment: UUID) {
        val gone = jdbc.sql("delete from run_comment c using activity a where c.id = :c and a.id = c.activity_id and (c.user_id = :u or a.user_id = :u)")
            .param("c", comment).param("u", userId).update()
        if (gone == 0) throw missing("Comment")
    }

    /** A friend's run to race, when they allow it. */
    fun ghost(userId: UUID, activity: UUID): GhostDto {
        val (runner, name) = jdbc.sql("select a.user_id, p.display_name $SEEN and $RACED and a.id = :a")
            .param("u", userId).param("from", from().toOffsetDateTime()).param("a", activity)
            .query { rs, _ -> rs.uuid("user_id") to rs.getString("display_name") }.optional().orElseThrow { missing("Run") }
        return ghost(activity, runner, name, whole = false)
    }

    /** One's own run to race, from door to door. */
    fun own(userId: UUID, activity: UUID): GhostDto {
        jdbc.sql("select 1 from activity where id = :a and user_id = :u and sport = 'RUNNING' and deleted_at is null and start_lat is not null").param("a", activity).param("u", userId)
            .query(Int::class.java).optional().orElseThrow { missing("Run") }
        plus.need(userId)
        return ghost(activity, userId, "", whole = true)
    }

    /** Where one's own run and those of friends went the same way: runs that may be raced, begun not far from it. */
    fun replays(userId: UUID, activity: UUID): ReplaysDto {
        val (lat, lng) = jdbc.sql("select start_lat, start_lng from activity where id = :a and user_id = :u and sport = 'RUNNING' and deleted_at is null").param("a", activity).param("u", userId)
            .query { rs, _ -> (rs.getObject("start_lat") as Double?) to (rs.getObject("start_lng") as Double?) }.optional().orElseThrow { missing("Run") }
        if (lat == null || lng == null) return ReplaysDto()
        val theirs = jdbc.sql(
            """
            select a.id, a.user_id, p.display_name $SEEN and $RACED and a.distance_m >= ${GhostDto.LEAST_M}
              and abs(a.start_lat - :lat) < $AROUND and abs(a.start_lng - :lng) < $AROUND * 1.5 order by a.start_at desc limit $COMPARED
            """,
        ).param("u", userId).param("from", from().toOffsetDateTime()).param("lat", lat).param("lng", lng)
            .query { rs, _ -> Triple(rs.uuid("id"), rs.uuid("user_id"), rs.getString("display_name")) }.list()
        if (theirs.isEmpty()) return ReplaysDto()
        val mine = track(activity, userId, whole = true) ?: return ReplaysDto()
        val found = theirs.mapNotNull { (id, runner, name) ->
            val (yours, other) = track(id, runner, whole = false)?.let { Replays.common(mine, it) } ?: return@mapNotNull null
            runner to ReplayDto(id.toString(), name, (yours.points.size - 1) * Replays.STEP_M, yours.dto(), other.dto())
        }
        return ReplaysDto(found.groupBy({ it.first }, { it.second }).values.map { runs -> runs.maxBy { it.meters } }.sortedByDescending { it.meters }.take(ReplaysDto.MOST))
    }

    private fun Track.dto() = TrackDto(ActivityMetrics.encodePolyline(points), seconds)

    private fun track(activity: UUID, runner: UUID, whole: Boolean): Track? {
        val streams = activities.streams(activity, setOf(StreamMetric.TIME_OFFSET, StreamMetric.LAT, StreamMetric.LNG)).associate { it.metric to it.values }
        return Ghosts.of(if (whole) null else Doorstep.of(jdbc, runner), streams[StreamMetric.TIME_OFFSET], streams[StreamMetric.LAT], streams[StreamMetric.LNG])?.let { (points, seconds) -> Track(points, seconds) }
    }

    private fun ghost(activity: UUID, runner: UUID, name: String, whole: Boolean): GhostDto {
        val way = track(activity, runner, whole)
            ?: throw ApiException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodes.INVALID_STATE, "This run is too short to race")
        return GhostDto(activity.toString(), name, ActivityMetrics.encodePolyline(way.points), way.seconds)
    }

    internal companion object {
        val LOOKS_BACK = 28.days
        const val MOST = 20

        /** Runs looked at for a replay, and how far off they may begin, in degrees. */
        const val COMPARED = 12
        const val AROUND = 0.05

        /** Comments of one runner under one run. */
        const val EACH = 20

        const val FOLLOWED = "exists (select 1 from follow f where f.user_id = :u and f.followed_id = a.user_id and f.accepted)"

        /** Racing shows where a run was: for friends alone, whoever sees the run. */
        const val RACED = "p.share_routes and a.source <> 'MANUAL' and exists (select 1 from friendship r where r.user_id = :u and r.friend_id = a.user_id)"

        /** The map is for followers alone, from when the runner agreed to the terms that say they see it. */
        const val MAPPED = "p.show_map and a.source <> 'MANUAL' and $FOLLOWED and exists (select 1 from user_account w where w.id = a.user_id and w.terms_version >= ${Terms.MAP})"

        /** The runs of others :u may see. */
        const val SEEN = """
            from activity a join user_profile p on p.user_id = a.user_id
            where a.user_id <> :u and (p.runs_for = 'EVERYONE' or p.runs_for = 'FOLLOWERS' and $FOLLOWED) and not a.hidden
              and a.sport = 'RUNNING' and a.deleted_at is null and a.start_at >= :from
              and not exists (select 1 from user_block b where (b.user_id = :u and b.blocked_id = a.user_id) or (b.user_id = a.user_id and b.blocked_id = :u))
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
        val weeks = members.map { (who, _) -> week(who, monday(who)) }
        return CrewDto(
            id.toString(), name, goal(weeks.map { it.usual }), weeks.sumOf { it.done },
            members.zip(weeks) { (who, called), w -> CrewMemberDto(called, w.done, you = who == userId) }.sortedByDescending { it.doneM },
        )
    }

    /** Friends' crews with room. */
    fun open(userId: UUID): List<CrewChoiceDto> = known(userId).filter { it.runners < CrewDto.MOST }

    /** The crews friends are in. */
    fun known(userId: UUID): List<CrewChoiceDto> = jdbc.sql(
        """
        select c.id, c.name, (select count(*) from crew_member n where n.crew_id = c.id) as runners from crew c
        where exists (select 1 from crew_member m join friendship f on f.friend_id = m.user_id where m.crew_id = c.id and f.user_id = :u) order by c.name, c.id
        """,
    ).param("u", userId).query { rs, _ -> CrewChoiceDto(rs.uuid("id").toString(), rs.getString("name"), rs.getInt("runners")) }.list()

    @Transactional
    fun start(userId: UUID, name: String) {
        val plain = name.trim()
        if (plain.isEmpty()) throw ApiException.validation(listOf(FieldError("name", "REQUIRED", "Give it a name")))
        if (plain.length > CrewDto.MAX_NAME) throw ApiException.validation(listOf(FieldError("name", "TOO_LONG", "Use at most ${CrewDto.MAX_NAME} characters")))
        Decent.check(plain, "name")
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

    /** This week's Monday, by someone's own clock. */
    fun monday(userId: UUID): LocalDate = Points.monday(clock.instant().toKotlinInstant().toLocalDateTime(points.zone(userId)).date)

    fun mine(userId: UUID): UUID? =
        jdbc.sql("select crew_id from crew_member where user_id = :u").param("u", userId).query { rs, _ -> rs.uuid("crew_id") }.optional().orElse(null)

    /** How much of its goal a crew ran in the week from [monday]: 1 for all of it. */
    fun share(crew: UUID, monday: LocalDate): Double {
        val weeks = jdbc.sql("select user_id from crew_member where crew_id = :c").param("c", crew).query { rs, _ -> rs.uuid("user_id") }.list().map { week(it, monday) }
        return if (weeks.isEmpty()) 0.0 else weeks.sumOf { it.done } / goal(weeks.map { it.usual })
    }

    /** What someone ran in the week from [monday], and in a usual week of the [WEEKS] before, by their own clock. */
    private fun week(userId: UUID, monday: LocalDate): Week {
        val zone = points.zone(userId)
        val start = monday.atStartOfDayIn(zone)
        val runs = jdbc.sql(
            """
            select start_at, distance_m from activity where user_id = :u and sport = 'RUNNING' and source <> 'MANUAL' and deleted_at is null and start_at >= :from and start_at < :until
            and distance_m is not null and coalesce(avg_speed_mps, 0) <= :fastest
            """,
        ).param("u", userId).param("from", monday.minus(DatePeriod(days = WEEKS * 7)).atStartOfDayIn(zone).toOffsetDateTime()).param("until", monday.plus(DatePeriod(days = 7)).atStartOfDayIn(zone).toOffsetDateTime()).param("fastest", PointRun.FASTEST_MPS)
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
