package io.fitplatform.backend.integration.garmin

import io.fitplatform.backend.common.toOffsetDateTime
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.util.UUID
import kotlin.time.Instant

/** What came of one Garmin activity (V11__garmin_sync.sql). */
enum class GarminResult { IMPORTED, DUPLICATE, NO_FILE, UNREADABLE, FAILED }

/** Where the older activities continue: those started on [before] or earlier, after the first [skip]. */
data class GarminHistory(val before: LocalDate? = null, val skip: Int = 0, val done: Boolean = false)

@Repository
class GarminSyncRepository(private val jdbc: JdbcClient) {

    fun known(userId: UUID, ids: Collection<Long>): Set<Long> {
        if (ids.isEmpty()) return emptySet()
        return jdbc.sql("select garmin_id from garmin_activity where user_id = :u and garmin_id in (:ids)")
            .param("u", userId).param("ids", ids).query { rs, _ -> rs.getLong(1) }.set()
    }

    fun record(userId: UUID, garminId: Long, result: GarminResult, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_activity (user_id, garmin_id, result, updated_at) values (:u, :id, :r, :now)
            on conflict (user_id, garmin_id) do update set
                result = excluded.result, attempts = garmin_activity.attempts + 1, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("id", garminId).param("r", result.name).param("now", now.toOffsetDateTime()).update()
    }

    /** Failed ones due for another try: 10 minutes after the first, then 40, 160 and so on, [maxAttempts] in all. */
    fun failed(userId: UUID, maxAttempts: Int, limit: Int, now: Instant): List<Long> =
        jdbc.sql(
            """
            select garmin_id from garmin_activity where user_id = :u and result = 'FAILED' and attempts < :max
                and updated_at <= :now - power(4, attempts - 1) * interval '10 minutes'
            order by updated_at limit :n
            """.trimIndent(),
        ).param("u", userId).param("max", maxAttempts).param("n", limit).param("now", now.toOffsetDateTime())
            .query { rs, _ -> rs.getLong(1) }.list()

    /** Null before the first sync. */
    fun history(userId: UUID): GarminHistory? =
        jdbc.sql("select before_day, skip, done from garmin_history where user_id = :u").param("u", userId)
            .query { rs, _ -> GarminHistory(rs.getObject(1, LocalDate::class.java), rs.getInt(2), rs.getBoolean(3)) }
            .optional().orElse(null)

    fun saveHistory(userId: UUID, h: GarminHistory, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_history (user_id, before_day, skip, done, updated_at) values (:u, :before, :skip, :done, :now)
            on conflict (user_id) do update set
                before_day = excluded.before_day, skip = excluded.skip, done = excluded.done, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("u", userId).param("before", h.before).param("skip", h.skip).param("done", h.done)
            .param("now", now.toOffsetDateTime()).update()
    }
}
