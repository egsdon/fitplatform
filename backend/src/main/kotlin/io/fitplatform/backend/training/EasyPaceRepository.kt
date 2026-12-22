package io.fitplatform.backend.training

import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.training.engine.EasyRun
import java.util.UUID
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** Each run's pace at an easy heart rate, worked out from its samples once: they never change. */
@Repository
class EasyPaceRepository(private val jdbc: JdbcClient) {

    /** By run, for the ones worked out at this heart rate; null for a run that wasn't easy. */
    fun kept(userId: UUID, from: Int, until: Int): Map<UUID, EasyRun?> =
        jdbc.sql(
            """
            select e.activity_id, e.seconds_per_km, e.seconds from run_easy_pace e join activity a on a.id = e.activity_id
            where a.user_id = :u and e.from_bpm = :from and e.until_bpm = :until
            """,
        ).param("u", userId).param("from", from).param("until", until)
            .query { rs, _ ->
                val pace = rs.getDouble("seconds_per_km").takeUnless { rs.wasNull() }
                rs.uuid("activity_id") to pace?.let { EasyRun(it, rs.getDouble("seconds")) }
            }.list().toMap()

    fun keep(run: UUID, from: Int, until: Int, easy: EasyRun?) {
        jdbc.sql(
            """
            insert into run_easy_pace (activity_id, from_bpm, until_bpm, seconds_per_km, seconds) values (:a, :from, :until, :pace, :seconds)
            on conflict (activity_id) do update set from_bpm = excluded.from_bpm, until_bpm = excluded.until_bpm,
              seconds_per_km = excluded.seconds_per_km, seconds = excluded.seconds
            """,
        ).param("a", run).param("from", from).param("until", until).param("pace", easy?.secondsPerKm, java.sql.Types.DOUBLE)
            .param("seconds", easy?.seconds ?: 0.0).update()
    }
}
