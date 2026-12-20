package io.fitplatform.backend.activity

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** V12 on activities stored before it: strength sessions lose their zeros, and everything else stays as it was. */
class NoDistanceSportsMigrationTest {

    @Test
    fun `zeros that were never measured become empty, and phones are told to fetch those activities again`() {
        EmbeddedPostgres.builder().start().use { postgres ->
            val source = postgres.postgresDatabase
            migrate(source, "11")
            val jdbc = JdbcClient.create(source)
            val user = UUID.randomUUID()
            jdbc.sql("insert into user_account values (:id, 'a@example.com', 'x', 'ACTIVE', now(), now())").param("id", user).update()
            val strength = jdbc.activity(user, "STRENGTH", "GARMIN", distance = 0.0, speed = 0.0, moving = 0.0)
            val run = jdbc.activity(user, "RUNNING", "GARMIN", distance = 5200.0, speed = 3.3, moving = 1560.0)
            val typedIn = jdbc.activity(user, "OTHER", "MANUAL", distance = 0.0, speed = null, moving = null)
            val before = jdbc.sql("select max(change_seq) from activity").query(Long::class.java).single()

            migrate(source, "12")

            with(jdbc.row(strength)) {
                for (column in listOf("distance_m", "avg_speed_mps", "max_speed_mps", "moving_s")) assertNull(this[column], column)
                assertEquals(2400.0, this["elapsed_s"])
                assertEquals(2L, this["version"])
                assertTrue(this["change_seq"] as Long > before)
            }
            assertEquals(listOf("HR", "TIME_OFFSET"), jdbc.streams(strength))
            assertNull(jdbc.sql("select distance_m from activity_lap where activity_id = :id").param("id", strength).query().singleRow()["distance_m"])

            with(jdbc.row(run)) {
                assertEquals(5200.0, this["distance_m"])
                assertEquals(1560.0, this["moving_s"])
                assertEquals(1L, this["version"])
            }
            assertEquals(listOf("DISTANCE", "HR", "TIME_OFFSET"), jdbc.streams(run))
            assertEquals(0.0, jdbc.row(typedIn)["distance_m"])
        }
    }

    private fun migrate(source: DataSource, target: String) {
        Flyway.configure().dataSource(source).locations("classpath:db/migration").target(target).load().migrate()
    }

    private fun JdbcClient.row(id: UUID) = sql("select * from activity where id = :id").param("id", id).query().singleRow()

    private fun JdbcClient.streams(id: UUID) =
        sql("select metric from activity_stream where activity_id = :id order by metric").param("id", id).query(String::class.java).list()

    private fun JdbcClient.activity(user: UUID, sport: String, source: String, distance: Double, speed: Double?, moving: Double?): UUID {
        val id = UUID.randomUUID()
        sql(
            """
            insert into activity (id, user_id, source, sport, name, start_at, elapsed_s, moving_s, distance_m,
                                  avg_speed_mps, max_speed_mps, version, created_at, updated_at, change_seq)
            values (:id, :user, :source, :sport, 'Test', now(), 2400, :moving, :distance, :speed, :speed, 1, now(), now(), nextval('sync_seq'))
            """,
        ).param("id", id).param("user", user).param("source", source).param("sport", sport)
            .param("moving", moving, java.sql.Types.DOUBLE).param("distance", distance).param("speed", speed, java.sql.Types.DOUBLE).update()
        sql("insert into activity_lap (activity_id, lap_index, start_at, distance_m) values (:id, 0, now(), :distance)")
            .param("id", id).param("distance", distance).update()
        for (metric in listOf("TIME_OFFSET", "DISTANCE", "HR")) {
            sql("insert into activity_stream values (:id, :metric, 'x', 1, 0, ''::bytea)").param("id", id).param("metric", metric).update()
        }
        return id
    }
}
