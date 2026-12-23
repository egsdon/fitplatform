package io.fitplatform.backend.friends

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.backend.rank.RunnerPoints
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.friends.BetDto
import io.fitplatform.contracts.api.friends.BetState
import io.fitplatform.contracts.api.friends.SillyBadge
import io.fitplatform.contracts.rank.PointRun
import java.sql.ResultSet
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Two friends, one distance, one day: whoever ran it first wins, and the other one wears a silly badge for a week. */
@Service
class Bets(private val jdbc: JdbcClient, private val points: RunnerPoints, private val plus: PlusService, private val clock: Clock) {
    private class Bet(val id: UUID, val asker: UUID, val friend: UUID, val meters: Int, val until: LocalDate, val endsAt: Instant, val takenAt: Instant?)

    /** [over] is when it was decided, null while it runs; [asker] and [friend] are the metres of each until then. */
    private class Score(val asker: Double, val friend: Double, val over: Instant?, val winner: UUID?)

    fun of(userId: UUID): List<BetDto> {
        val now = now()
        return jdbc.sql(
            """
            select b.*, p.display_name from bet b
            join friendship f on f.user_id = :u and f.friend_id = case when b.user_id = :u then b.friend_id else b.user_id end
            join user_profile p on p.user_id = f.friend_id
            where (b.user_id = :u or b.friend_id = :u) and (b.taken_at is null and b.ends_at > :now or b.taken_at is not null and b.ends_at > :old) order by b.ends_at, b.id
            """,
        ).param("u", userId).param("now", now.toOffsetDateTime()).param("old", (now - WORN).toOffsetDateTime()).query { rs, _ -> rs.bet() to rs.getString("display_name") }.list().mapNotNull { (b, name) ->
            val asked = b.asker == userId
            if (b.takenAt == null) return@mapNotNull BetDto(b.id.toString(), name, b.meters, b.until, if (asked) BetState.ASKED else BetState.INVITED)
            val s = score(b, b.takenAt)
            if (s.over != null && s.over < now - WORN) return@mapNotNull null
            val state = when {
                s.over == null -> BetState.RUNNING
                s.winner == null -> BetState.BOTH_LOST
                else -> if (s.winner == userId) BetState.WON else BetState.LOST
            }
            BetDto(b.id.toString(), name, b.meters, b.until, state, if (asked) s.asker else s.friend, if (asked) s.friend else s.asker)
        }.sortedBy { ORDER.indexOf(it.state) }
    }

    /** The badge of who lost a bet in the last week. */
    fun badge(userId: UUID): SillyBadge? {
        val now = now()
        return jdbc.sql("select b.* from bet b where (b.user_id = :u or b.friend_id = :u) and b.taken_at is not null and b.ends_at > :old order by b.taken_at desc, b.id")
            .param("u", userId).param("old", (now - WORN).toOffsetDateTime()).query { rs, _ -> rs.bet() }.list()
            .firstOrNull { b -> score(b, b.takenAt!!).let { it.over != null && it.over >= now - WORN && it.winner != userId } }
            ?.let { SillyBadge.entries[Math.floorMod(it.id.hashCode(), SillyBadge.entries.size)] }
    }

    private fun score(b: Bet, taken: Instant): Score {
        val asker = runs(b.asker, taken, b.endsAt)
        val friend = runs(b.friend, taken, b.endsAt)
        fun there(runs: List<Pair<Instant, Double>>): Instant? {
            var sum = 0.0
            return runs.firstOrNull { sum += it.second; sum >= b.meters }?.first
        }
        val a = there(asker)
        val f = there(friend)
        val over = listOfNotNull(a, f).minOrNull() ?: b.endsAt.takeIf { it <= now() }
        fun until(runs: List<Pair<Instant, Double>>) = runs.sumOf { if (over == null || it.first <= over) it.second else 0.0 }
        val winner = when {
            a == null && f == null -> null
            f == null || a != null && a <= f -> b.asker
            else -> b.friend
        }
        return Score(until(asker), until(friend), over, winner)
    }

    /** When each run ended and how far it was, in order. */
    private fun runs(userId: UUID, from: Instant, until: Instant): List<Pair<Instant, Double>> = jdbc.sql(
        """
        select start_at, coalesce(elapsed_s, 0) as took, distance_m from activity where user_id = :u and sport = 'RUNNING' and source <> 'MANUAL' and deleted_at is null
        and start_at >= :from and start_at < :until and distance_m is not null and coalesce(avg_speed_mps, 0) <= :fastest
        """,
    ).param("u", userId).param("from", from.toOffsetDateTime()).param("until", until.toOffsetDateTime()).param("fastest", PointRun.FASTEST_MPS)
        .query { rs, _ -> rs.instant("start_at") + rs.getDouble("took").seconds to rs.getDouble("distance_m") }.list().sortedBy { it.first }

    @Transactional
    fun ask(userId: UUID, friend: UUID, meters: Int, until: LocalDate) {
        val zone = points.zone(userId)
        val today = now().toLocalDateTime(zone).date
        if (meters !in BetDto.MIN_KM * 1000..BetDto.MAX_KM * 1000) throw ApiException.validation(listOf(FieldError("meters", "INVALID", "Pick ${BetDto.MIN_KM} to ${BetDto.MAX_KM} km")))
        if (until < today || until > today.plus(DatePeriod(days = BetDto.MAX_DAYS))) throw ApiException.validation(listOf(FieldError("until", "INVALID", "Pick a day in the next two weeks")))
        // Held until this is done, so that two asked at once don't both get through.
        jdbc.sql("select 1 from friendship where user_id = :u and friend_id = :f for update").param("u", userId).param("f", friend).query(Int::class.java).optional().orElseThrow { missing("Friend") }
        plus.need(userId)
        if (open(userId, friend)) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "You two have a bet already")
        jdbc.sql("insert into bet (id, user_id, friend_id, meters, until, ends_at, asked_at) values (:b, :u, :f, :m, :d, :ends, :now)")
            .param("b", UUID.randomUUID()).param("u", userId).param("f", friend).param("m", meters).param("d", until.toJavaLocalDate())
            .param("ends", until.plus(DatePeriod(days = 1)).atStartOfDayIn(zone).toOffsetDateTime()).param("now", now().toOffsetDateTime()).update()
    }

    private fun open(a: UUID, b: UUID): Boolean =
        jdbc.sql("select b.* from bet b where (b.user_id = :a and b.friend_id = :b or b.user_id = :b and b.friend_id = :a) and b.ends_at > :now")
            .param("a", a).param("b", b).param("now", now().toOffsetDateTime()).query { rs, _ -> rs.bet() }.list().any { it.takenAt == null || score(it, it.takenAt).over == null }

    /** Yes from who was asked; no from either, until it is taken. */
    fun answer(userId: UUID, id: UUID, yes: Boolean) {
        val done = if (yes) {
            jdbc.sql("update bet set taken_at = :now where id = :b and friend_id = :u and taken_at is null and ends_at > :now").param("now", now().toOffsetDateTime()).param("b", id).param("u", userId).update()
        } else {
            jdbc.sql("delete from bet where id = :b and (friend_id = :u or user_id = :u) and taken_at is null").param("b", id).param("u", userId).update()
        }
        if (done == 0) throw missing("Bet")
    }

    private fun ResultSet.bet() = Bet(
        uuid("id"), uuid("user_id"), uuid("friend_id"), getInt("meters"), getDate("until").toLocalDate().toKotlinLocalDate(), instant("ends_at"),
        if (getObject("taken_at") == null) null else instant("taken_at"),
    )

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        /** How long a badge is worn, and a decided bet shown. */
        val WORN = 7.days
        val ORDER = listOf(BetState.INVITED, BetState.RUNNING, BetState.ASKED, BetState.WON, BetState.LOST, BetState.BOTH_LOST)
    }
}
