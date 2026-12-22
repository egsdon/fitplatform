package io.fitplatform.backend.integration.intervals

import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.util.UUID
import kotlin.time.Instant

/** A person's intervals.icu connection (V15__intervals.sql). */
class IntervalsConnection(
    val userId: UUID,
    val apiKeyEnc: ByteArray,
    val athleteId: String,
    val athleteName: String?,
    val keyRefused: Boolean,
    val garminUpload: Boolean?,
    val connectedAt: Instant,
    val syncedSeq: Long?,
    val checkedAt: Instant?,
    val lastSentAt: Instant?,
    val notSendable: Int,
    val failures: Int,
    val nextAttemptAt: Instant?,
    val lastError: String?,
)

/** What someone chose to send. */
class Chosen(val plans: Set<UUID>, val workouts: Set<UUID>) {
    operator fun contains(w: ScheduledWorkoutDto): Boolean = UUID.fromString(w.id) in workouts || w.planId?.let { UUID.fromString(it) in plans } == true
}

/** A workout as it was sent to the calendar. */
class SentWorkout(val workoutId: UUID, val scheduledOn: LocalDate, val contentHash: String, val eventId: Long?)

@Repository
class IntervalsRepository(private val jdbc: JdbcClient) {

    fun find(userId: UUID): IntervalsConnection? =
        jdbc.sql("select * from intervals_connection where user_id = :u").param("u", userId)
            .query { rs, _ -> rs.toConnection() }.optional().orElse(null)

    fun connected(): List<IntervalsConnection> =
        jdbc.sql("select * from intervals_connection where status = 'CONNECTED' order by user_id").query { rs, _ -> rs.toConnection() }.list()

    /**
     * Saves the key. Another intervals.icu account than before starts with nothing chosen and nothing sent:
     * what went to the old one isn't on the new one's calendar.
     */
    fun connect(userId: UUID, apiKeyEnc: ByteArray, athleteId: String, athleteName: String?, now: Instant) {
        val before = find(userId)
        if (before != null && before.athleteId != athleteId) forgetAll(userId)
        jdbc.sql(
            """
            insert into intervals_connection (user_id, api_key_enc, athlete_id, athlete_name, status, connected_at, updated_at)
            values (:u, :key, :athlete, :name, 'CONNECTED', :now, :now)
            on conflict (user_id) do update set
                api_key_enc = excluded.api_key_enc, athlete_id = excluded.athlete_id, athlete_name = excluded.athlete_name,
                status = 'CONNECTED', connected_at = excluded.connected_at, synced_seq = null, checked_at = null,
                failures = 0, next_attempt_at = null, last_error = null, last_error_at = null, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("key", apiKeyEnc).param("athlete", athleteId).param("name", athleteName)
            .param("now", now.toOffsetDateTime()).update()
    }

    /** Forgets the key and what was sent. */
    fun delete(userId: UUID) {
        jdbc.sql("delete from intervals_connection where user_id = :u").param("u", userId).update()
    }

    /** The highest change number of the person's workouts, deleted ones included: it goes up with every change. */
    fun workoutSeq(userId: UUID): Long =
        jdbc.sql("select coalesce(max(change_seq), 0) from scheduled_workout where user_id = :u").param("u", userId)
            .query(Long::class.java).single()

    fun chosen(userId: UUID): Chosen {
        val rows = jdbc.sql("select plan_id, workout_id from intervals_chosen where user_id = :u order by chosen_at").param("u", userId)
            .query { rs, _ -> rs.getObject("plan_id", UUID::class.java) to rs.getObject("workout_id", UUID::class.java) }.list()
        return Chosen(rows.mapNotNull { it.first }.toSet(), rows.mapNotNull { it.second }.toSet())
    }

    fun choosePlan(userId: UUID, planId: UUID) {
        jdbc.sql("insert into intervals_chosen (user_id, plan_id) values (:u, :p) on conflict do nothing").param("u", userId).param("p", planId).update()
    }

    fun chooseWorkout(userId: UUID, workoutId: UUID) {
        jdbc.sql("insert into intervals_chosen (user_id, workout_id) values (:u, :w) on conflict do nothing").param("u", userId).param("w", workoutId).update()
    }

    /** With those of its workouts that were chosen one by one: the plan is taken off as a whole. */
    fun dropPlan(userId: UUID, planId: UUID) {
        jdbc.sql(
            """
            delete from intervals_chosen where user_id = :u
                and (plan_id = :p or workout_id in (select id from scheduled_workout where user_id = :u and plan_id = :p))
            """.trimIndent(),
        ).param("u", userId).param("p", planId).update()
    }

    fun dropWorkout(userId: UUID, workoutId: UUID) {
        jdbc.sql("delete from intervals_chosen where user_id = :u and workout_id = :w").param("u", userId).param("w", workoutId).update()
    }

    fun sent(userId: UUID): List<SentWorkout> =
        jdbc.sql("select * from intervals_sent_workout where user_id = :u").param("u", userId).query { rs, _ ->
            SentWorkout(
                rs.uuid("workout_id"),
                rs.getObject("scheduled_on", java.time.LocalDate::class.java).toKotlinLocalDate(),
                rs.getString("content_hash"),
                rs.getLong("event_id").takeUnless { rs.wasNull() },
            )
        }.list()

    fun countSentFrom(userId: UUID, from: LocalDate): Int =
        jdbc.sql("select count(*) from intervals_sent_workout where user_id = :u and scheduled_on >= :from")
            .param("u", userId).param("from", from.toJavaLocalDate()).query(Int::class.java).single()

    fun markSent(userId: UUID, workouts: List<SentWorkout>, now: Instant) {
        workouts.forEach { w ->
            jdbc.sql(
                """
                insert into intervals_sent_workout (user_id, workout_id, scheduled_on, content_hash, event_id, sent_at)
                values (:u, :w, :on, :hash, :event, :now)
                on conflict (user_id, workout_id) do update set scheduled_on = excluded.scheduled_on,
                    content_hash = excluded.content_hash, event_id = coalesce(excluded.event_id, intervals_sent_workout.event_id),
                    sent_at = excluded.sent_at
                """.trimIndent(),
            ).param("u", userId).param("w", w.workoutId).param("on", w.scheduledOn.toJavaLocalDate()).param("hash", w.contentHash)
                .param("event", w.eventId).param("now", now.toOffsetDateTime()).update()
        }
    }

    fun forget(userId: UUID, workoutIds: Collection<UUID>) {
        if (workoutIds.isEmpty()) return
        jdbc.sql("delete from intervals_sent_workout where user_id = :u and workout_id in (:w)")
            .param("u", userId).param("w", workoutIds).update()
    }

    /** Workouts long past are left on the calendar as they are, and needn't be remembered. */
    fun forgetBefore(userId: UUID, day: LocalDate) {
        jdbc.sql("delete from intervals_sent_workout where user_id = :u and scheduled_on < :d")
            .param("u", userId).param("d", day.toJavaLocalDate()).update()
    }

    private fun forgetAll(userId: UUID) {
        jdbc.sql("delete from intervals_chosen where user_id = :u").param("u", userId).update()
        jdbc.sql("delete from intervals_sent_workout where user_id = :u").param("u", userId).update()
    }

    fun markGarminUpload(userId: UUID, on: Boolean) {
        jdbc.sql("update intervals_connection set garmin_upload = :on where user_id = :u").param("on", on).param("u", userId).update()
    }

    /** A check went through: [seq] is the change number it started from. */
    fun markChecked(userId: UUID, seq: Long, notSendable: Int, sentAny: Boolean, now: Instant) {
        jdbc.sql(
            """
            update intervals_connection set synced_seq = :seq, checked_at = :now, not_sendable = :ns,
                last_sent_at = case when cast(:sent as boolean) then :now else last_sent_at end,
                failures = 0, next_attempt_at = null, last_error = null, last_error_at = null, updated_at = :now
            where user_id = :u and status = 'CONNECTED'
            """.trimIndent(),
        ).param("seq", seq).param("ns", notSendable).param("sent", sentAny).param("now", now.toOffsetDateTime())
            .param("u", userId).update()
    }

    /** A check failed in a way that may pass: tried again from [retryAt]. */
    fun markFailed(userId: UUID, error: String, retryAt: Instant, now: Instant) {
        jdbc.sql(
            """
            update intervals_connection set failures = failures + 1, next_attempt_at = :retry, last_error = :e,
                last_error_at = :now, updated_at = :now
            where user_id = :u
            """.trimIndent(),
        ).param("retry", retryAt.toOffsetDateTime()).param("e", error).param("now", now.toOffsetDateTime()).param("u", userId).update()
    }

    /** intervals.icu no longer takes the key: nothing more is sent until a new one is given. */
    fun markKeyRefused(userId: UUID, error: String, now: Instant) {
        jdbc.sql(
            """
            update intervals_connection set status = 'KEY_REFUSED', last_error = :e, last_error_at = :now, updated_at = :now
            where user_id = :u
            """.trimIndent(),
        ).param("e", error).param("now", now.toOffsetDateTime()).param("u", userId).update()
    }

    private fun ResultSet.toConnection() = IntervalsConnection(
        userId = uuid("user_id"),
        apiKeyEnc = getBytes("api_key_enc"),
        athleteId = getString("athlete_id"),
        athleteName = getString("athlete_name"),
        keyRefused = getString("status") == "KEY_REFUSED",
        garminUpload = getBoolean("garmin_upload").takeUnless { wasNull() },
        connectedAt = instantOrNull("connected_at")!!,
        syncedSeq = getLong("synced_seq").takeUnless { wasNull() },
        checkedAt = instantOrNull("checked_at"),
        lastSentAt = instantOrNull("last_sent_at"),
        notSendable = getInt("not_sendable"),
        failures = getInt("failures"),
        nextAttemptAt = instantOrNull("next_attempt_at"),
        lastError = getString("last_error"),
    )
}
