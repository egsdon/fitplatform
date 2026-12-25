package io.fitplatform.backend

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.simple.JdbcClient
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** What infra/server/db-user.sql makes of the database on a server, which these tests' own databases get as well. */
class DatabaseUserTest : IntegrationTest() {

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Test
    fun `the app isn't the database's administrator`() {
        assertEquals("fitplatform_app", jdbc.sql("select current_user::text").query(String::class.java).single())
        assertEquals(false, jdbc.sql("select rolsuper from pg_roles where rolname = current_user").query(Boolean::class.java).single())
        for (forbidden in listOf("select rolpassword from pg_authid", "select pg_read_file('postgresql.conf')", "create role another", "create database another")) {
            assertFailsWith<DataAccessException>(forbidden) { jdbc.sql(forbidden).query().listOfRows() }
        }
    }

    @Test
    fun `a server from before gets it without losing anything, and can be updated after`() {
        EmbeddedPostgres.builder().start().use { postgres ->
            fun migrate(as_: javax.sql.DataSource, target: String) =
                Flyway.configure().dataSource(as_).locations("classpath:db/migration").target(target).load().migrate()
            val admin = JdbcClient.create(postgres.postgresDatabase)
            migrate(postgres.postgresDatabase, "20")
            admin.sql("insert into user_account values (gen_random_uuid(), 'a@example.com', 'x', 'ACTIVE', now(), now())").update()

            repeat(2) { giveToTheApp(postgres) }

            val app = postgres.getDatabase(APP_USER, "postgres")
            migrate(app, "latest")
            assertEquals(1, JdbcClient.create(app).sql("select count(*) from user_account").query(Int::class.java).single())
            val others = "select c.relname from pg_class c where c.relnamespace = 'public'::regnamespace and pg_get_userbyid(c.relowner) <> '$APP_USER'"
            assertEquals(emptyList(), admin.sql(others).query(String::class.java).list())
        }
    }

    companion object {
        const val APP_USER = "fitplatform_app"

        /** As deploy.sh does. Without a password: these databases let anyone on this computer in. */
        fun giveToTheApp(postgres: EmbeddedPostgres) {
            JdbcClient.create(postgres.postgresDatabase).sql(Files.readString(Path.of("../infra/server/db-user.sql"))).update()
        }
    }
}
