package io.fitplatform.backend.progress

import io.fitplatform.contracts.api.progress.GarminPredictionDto
import java.time.LocalDate
import java.util.UUID
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** Garmin's predicted race times, as the user set them: one for a distance. */
@Repository
class GarminPredictionRepository(private val jdbc: JdbcClient) {
    /** Shortest first. */
    fun all(userId: UUID): List<GarminPredictionDto> =
        jdbc.sql("select distance_m, seconds, set_on from garmin_prediction where user_id = :u order by distance_m").param("u", userId)
            .query { rs, _ -> GarminPredictionDto(rs.getDouble(1), rs.getInt(2), rs.getObject(3, LocalDate::class.java).toKotlinLocalDate()) }.list()

    fun save(userId: UUID, time: GarminPredictionDto) {
        jdbc.sql(
            """
            insert into garmin_prediction (user_id, distance_m, seconds, set_on) values (:u, :d, :s, :on)
            on conflict (user_id, distance_m) do update set seconds = excluded.seconds, set_on = excluded.set_on
            """.trimIndent(),
        ).param("u", userId).param("d", time.distanceMeters).param("s", time.seconds).param("on", time.on.toJavaLocalDate()).update()
    }

    fun delete(userId: UUID, distanceMeters: Double) {
        jdbc.sql("delete from garmin_prediction where user_id = :u and distance_m = :d").param("u", userId).param("d", distanceMeters).update()
    }
}
