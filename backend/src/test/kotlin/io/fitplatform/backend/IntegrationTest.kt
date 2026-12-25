package io.fitplatform.backend

import io.fitplatform.backend.common.BodyLimitFilter
import io.fitplatform.backend.journey.FakeRoads
import io.fitplatform.backend.streets.FakeStreets
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ApiProblem
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockMultipartFile
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.RequestBuilder
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import java.security.SecureRandom
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals

/**
 * Boots the full application against a real PostgreSQL (embedded binaries, no Docker needed),
 * with Flyway migrations applied. One database is shared by all test classes; tests use unique emails. Runs of the
 * tests before are gone: two people with the very same run is something the app looks at.
 */
@SpringBootTest
abstract class IntegrationTest {

    @Autowired
    private lateinit var context: WebApplicationContext

    protected lateinit var mvc: MockMvc

    @BeforeEach
    fun forgetOtherRuns(@Autowired jdbc: JdbcClient) {
        jdbc.sql("delete from activity").update()
    }

    @BeforeEach
    fun setUpMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters<DefaultMockMvcBuilder>(context.getBean(BodyLimitFilter::class.java))
            .apply<DefaultMockMvcBuilder>(springSecurity())
            .build()
    }

    protected fun uniqueEmail() = "runner-${UUID.randomUUID()}@example.com"

    protected fun register(
        email: String = uniqueEmail(),
        password: String = "correct horse battery",
        displayName: String = "Test Runner",
        timezone: String = "Europe/Rome",
    ): TokenResponse {
        val res = perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(email, password, displayName, timezone)))
        assertEquals(201, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    protected fun perform(builder: RequestBuilder): MvcResult = mvc.perform(builder).andReturn()

    /** Imports one FIT file and returns the new activity's id. */
    protected fun importFit(token: String, bytes: ByteArray): String {
        val res = perform(
            MockMvcRequestBuilders.multipart(ApiPaths.ACTIVITIES_IMPORT)
                .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "activity.fit", "application/octet-stream", bytes))
                .header("Authorization", "Bearer $token"),
        )
        assertEquals(200, res.response.status, res.response.contentAsString)
        val item = res.decode<ImportResultDto>().items.single()
        return item.activityId ?: error("Not imported: ${item.status} ${item.message}")
    }

    private val runners = mutableListOf<String>()

    /** [days] ago, at a second of this runner's own: nobody starts and stops exactly as someone else does. */
    protected fun ago(days: Int, token: String): Instant {
        if (token !in runners) runners += token
        return Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(days.toLong(), ChronoUnit.DAYS).minusSeconds(runners.indexOf(token).toLong())
    }

    protected fun MvcResult.problem(expectedStatus: Int): ApiProblem {
        assertEquals(expectedStatus, response.status, response.contentAsString)
        assertEquals(ApiPaths.PROBLEM_CONTENT_TYPE, response.contentType?.substringBefore(';'))
        return decode<ApiProblem>()
    }

    companion object {
        private val postgres: EmbeddedPostgres by lazy { EmbeddedPostgres.builder().start().also(DatabaseUserTest::giveToTheApp) }
        private val jwtSecret = Base64.getEncoder().encodeToString(ByteArray(48).also(SecureRandom()::nextBytes))
        val storageDir: java.nio.file.Path = java.nio.file.Files.createTempDirectory("fitplatform-blobs")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { postgres.getJdbcUrl(DatabaseUserTest.APP_USER, "postgres") }
            registry.add("spring.datasource.username") { DatabaseUserTest.APP_USER }
            registry.add("spring.datasource.password") { "postgres" }
            registry.add("fitplatform.security.jwt-secret") { jwtSecret }
            registry.add("fitplatform.roads.base-url") { FakeRoads.url }
            registry.add("fitplatform.streets.base-url") { FakeStreets.url }
            registry.add("fitplatform.map.elsewhere-url") { "http://127.0.0.1:9" } // no one there
            registry.add("fitplatform.streets.when-opened") { "false" } // tests call it with the time they need
            registry.add("fitplatform.storage.local-dir") { storageDir.toString() }
        }
    }
}

// Top-level rather than members: the Spring plugin opens test classes, and inline members must be final.

inline fun <reified T> post(path: String, body: T, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.post(path).json(body).bearer(token)

inline fun <reified T> put(path: String, body: T, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.put(path).json(body).bearer(token)

inline fun <reified T> patch(path: String, body: T, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.patch(path).json(body).bearer(token)

fun get(path: String, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.get(path).bearer(token)

/** A POST with no body, for actions such as approve or skip. */
fun postAction(path: String, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.post(path).bearer(token)

/** A PUT that says everything in its address. */
fun putAction(path: String, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.put(path).bearer(token)

fun delete(path: String, token: String? = null): MockHttpServletRequestBuilder =
    MockMvcRequestBuilders.delete(path).bearer(token)

inline fun <reified T> MockHttpServletRequestBuilder.json(body: T): MockHttpServletRequestBuilder =
    contentType(MediaType.APPLICATION_JSON).content(ContractsJson.encodeToString(serializer<T>(), body))

fun MockHttpServletRequestBuilder.bearer(token: String?): MockHttpServletRequestBuilder =
    apply { if (token != null) header("Authorization", "Bearer $token") }

inline fun <reified T> MvcResult.decode(): T = decode(serializer<T>())

fun <T> MvcResult.decode(s: KSerializer<T>): T = ContractsJson.decodeFromString(s, response.contentAsString)
