package io.fitplatform.backend.integration

import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.integration.garmin.GarminConnectionService
import io.fitplatform.backend.integration.garmin.Pkce
import io.fitplatform.backend.postAction
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.integration.AccessTier
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationProvider
import io.fitplatform.contracts.api.integration.IntegrationStatus
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Connecting Garmin against a stand-in token endpoint that answers as RFC 6749 describes. Garmin's own responses
 * aren't known here (its documentation is for program members), so this checks the standard flow: the PKCE
 * challenge matches the verifier sent with the code, tokens are stored encrypted, a state works once, refresh, and
 * a refused refresh. Checking against Garmin itself is in docs/06-your-part.md, item 2.
 */
class GarminConnectionTest : IntegrationTest() {

    @Autowired
    private lateinit var garmin: GarminConnectionService

    @Autowired
    private lateinit var jdbc: JdbcClient

    @BeforeEach
    fun resetTokenEndpoint() {
        received.clear()
        answers.clear()
    }

    @Test
    fun `connecting gives the sign-in address, exchanges the code with PKCE and stores the tokens encrypted`() {
        val me = register()
        val before = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single()
        assertEquals(IntegrationProvider.GARMIN, before.provider)
        assertTrue(before.configured)
        assertEquals(IntegrationStatus.NOT_CONNECTED, before.status)

        val url = URI(perform(postAction(ApiPaths.GARMIN_CONNECT, me.accessToken)).decode<ConnectIntegrationDto>().authorizeUrl)
        assertEquals("https://garmin-sign-in.test/oauth2Confirm", "${url.scheme}://${url.host}${url.path}")
        val query = form(url.rawQuery)
        assertEquals("code", query["response_type"])
        assertEquals(CLIENT_ID, query["client_id"])
        assertEquals(REDIRECT, query["redirect_uri"])
        assertEquals("S256", query["code_challenge_method"])
        val state = assertNotNull(query["state"])

        answers += 200 to """{"access_token":"access-1","refresh_token":"refresh-1","expires_in":3600,"token_type":"bearer","scope":"read write"}"""
        assertEquals("fitplatform://integrations/garmin?result=connected", callback(state, code = "the-code"))

        val sent = received.single()
        assertEquals("authorization_code", sent["grant_type"])
        assertEquals("the-code", sent["code"])
        assertEquals(REDIRECT, sent["redirect_uri"])
        assertEquals(CLIENT_ID, sent["client_id"])
        assertEquals(CLIENT_SECRET, sent["client_secret"])
        assertEquals(query["code_challenge"], Pkce.challenge(assertNotNull(sent["code_verifier"])), "The verifier answers the challenge")

        val after = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single()
        assertEquals(IntegrationStatus.CONNECTED, after.status)
        assertEquals(AccessTier.PERSONAL, after.accessTier)
        assertEquals(listOf("read", "write"), after.grantedScopes)
        assertNotNull(after.connectedAt)
        assertFalse(after.capabilities.activityImport, "Nothing syncs until Garmin's API client exists")
        assertFalse(after.capabilities.workoutPublish)

        val stored = jdbc.sql("select access_token_enc, refresh_token_enc from external_integration where user_id = :u")
            .param("u", UUID.fromString(me.userId))
            .query { rs, _ -> rs.getBytes(1) + rs.getBytes(2) }.single()
        val asText = String(stored, Charsets.ISO_8859_1)
        assertFalse("access-1" in asText || "refresh-1" in asText, "Tokens are stored encrypted")
        assertEquals("access-1", garmin.accessToken(UUID.fromString(me.userId)))

        // The export has the connection, never its tokens.
        val zip = perform(get(ApiPaths.ME_EXPORT, me.accessToken)).response.contentAsByteArray
        val accountJson = unzip(zip).getValue(AccountExportDto.ACCOUNT_FILE).decodeToString()
        assertFalse("access-1" in accountJson || "refresh-1" in accountJson)
        val exported = ContractsJson.decodeFromString(AccountExportDto.serializer(), accountJson).integrations.single()
        assertEquals(IntegrationStatus.CONNECTED, exported.status)
    }

    @Test
    fun `a state works once, and not after 10 minutes`() {
        val me = register()
        val state = start(me.accessToken)
        answers += 200 to """{"access_token":"a","expires_in":3600}"""
        assertEquals("fitplatform://integrations/garmin?result=connected", callback(state, code = "c"))
        assertEquals("fitplatform://integrations/garmin?result=error&reason=expired", callback(state, code = "c"))
        assertEquals(1, received.size, "A used state isn't exchanged again")

        val late = start(me.accessToken)
        jdbc.sql("update oauth_pending_auth set expires_at = now() - interval '1 second' where state = :s").param("s", late).update()
        assertEquals("fitplatform://integrations/garmin?result=error&reason=expired", callback(late, code = "c"))
        assertEquals("fitplatform://integrations/garmin?result=error&reason=expired", callback("never-issued", code = "c"))
        assertEquals(1, received.size)
    }

    @Test
    fun `declining at Garmin, or a refused exchange, leaves it not connected`() {
        val me = register()
        assertEquals("fitplatform://integrations/garmin?result=error&reason=denied", callback(start(me.accessToken), error = "access_denied"))
        answers += 400 to """{"error":"invalid_grant","error_description":"Code expired"}"""
        assertEquals("fitplatform://integrations/garmin?result=error&reason=exchange_failed", callback(start(me.accessToken), code = "old"))
        answers += 200 to """{"token_type":"bearer"}"""
        assertEquals("fitplatform://integrations/garmin?result=error&reason=exchange_failed", callback(start(me.accessToken), code = "c"))
        val status = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single().status
        assertEquals(IntegrationStatus.NOT_CONNECTED, status)
    }

    @Test
    fun `an expired access token is refreshed, and a refused refresh asks to connect again`() {
        val me = register()
        val user = UUID.fromString(me.userId)
        answers += 200 to """{"access_token":"access-1","refresh_token":"refresh-1","expires_in":3600}"""
        callback(start(me.accessToken), code = "c")
        received.clear()

        expireAccessToken(user)
        // No new refresh token in the answer: the old one is kept (RFC 6749 §6).
        answers += 200 to """{"access_token":"access-2","expires_in":3600}"""
        assertEquals("access-2", garmin.accessToken(user))
        assertEquals("refresh_token", received.single()["grant_type"])
        assertEquals("refresh-1", received.single()["refresh_token"])
        assertEquals("access-2", garmin.accessToken(user), "Good for an hour: not refreshed again")
        assertEquals(1, received.size)

        expireAccessToken(user)
        answers += 400 to """{"error":"invalid_grant"}"""
        assertNull(garmin.accessToken(user))
        val status = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single()
        assertEquals(IntegrationStatus.NEEDS_REAUTH, status.status)
        assertNotNull(status.lastError)
        assertNull(status.connectedAt)

        // Connecting again clears it.
        answers += 200 to """{"access_token":"access-3","expires_in":3600}"""
        callback(start(me.accessToken), code = "c")
        val again = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single()
        assertEquals(IntegrationStatus.CONNECTED, again.status)
        assertNull(again.lastError)
    }

    @Test
    fun `disconnecting forgets the tokens`() {
        val me = register()
        answers += 200 to """{"access_token":"access-1","refresh_token":"refresh-1","expires_in":3600}"""
        callback(start(me.accessToken), code = "c")
        assertEquals(204, perform(delete(ApiPaths.INTEGRATION_GARMIN, me.accessToken)).response.status)

        val status = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single()
        assertEquals(IntegrationStatus.NOT_CONNECTED, status.status)
        assertNull(garmin.accessToken(UUID.fromString(me.userId)))
        val tokens = jdbc.sql("select count(*) from external_integration where user_id = :u and (access_token_enc is not null or refresh_token_enc is not null)")
            .param("u", UUID.fromString(me.userId)).query(Int::class.java).single()
        assertEquals(0, tokens)
        assertEquals(204, perform(delete(ApiPaths.INTEGRATION_GARMIN, me.accessToken)).response.status, "Again: nothing to do")
    }

    @Test
    fun `one person's sign-in can't be finished into another's account`() {
        val a = register()
        val b = register()
        answers += 200 to """{"access_token":"a","expires_in":3600}"""
        callback(start(a.accessToken), code = "c")
        assertEquals(IntegrationStatus.CONNECTED, perform(get(ApiPaths.INTEGRATIONS, a.accessToken)).decode<List<IntegrationDto>>().single().status)
        assertEquals(IntegrationStatus.NOT_CONNECTED, perform(get(ApiPaths.INTEGRATIONS, b.accessToken)).decode<List<IntegrationDto>>().single().status)
    }

    private fun start(token: String): String {
        val url = perform(postAction(ApiPaths.GARMIN_CONNECT, token)).decode<ConnectIntegrationDto>().authorizeUrl
        return assertNotNull(form(URI(url).rawQuery)["state"])
    }

    /** What Garmin's redirect does: the browser opens the callback, with no token. Returns where it is sent. */
    private fun callback(state: String, code: String? = null, error: String? = null): String {
        val request = get(ApiPaths.GARMIN_CALLBACK).param("state", state)
        code?.let { request.param("code", it) }
        error?.let { request.param("error", it) }
        val response = perform(request).response
        assertEquals(302, response.status)
        return assertNotNull(response.getHeader("Location"))
    }

    private fun expireAccessToken(user: UUID) {
        jdbc.sql("update external_integration set token_expires_at = now() - interval '1 second' where user_id = :u").param("u", user).update()
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                put(entry.name, zip.readAllBytes())
            }
        }
    }

    companion object {
        private const val CLIENT_ID = "test-client"
        private const val CLIENT_SECRET = "test-secret"
        private const val REDIRECT = "https://api.fitplatform.test/api/v1/integrations/garmin/callback"

        /** Forms the token endpoint received, and the answers it gives next (status to body); 500 when none is set. */
        private val received = ConcurrentLinkedDeque<Map<String, String>>()
        private val answers = ConcurrentLinkedDeque<Pair<Int, String>>()

        private val tokenEndpoint: HttpServer by lazy {
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/oauth/token") { exchange ->
                    received += form(exchange.requestBody.readAllBytes().decodeToString())
                    val (status, body) = answers.pollFirst() ?: (500 to """{"error":"server_error"}""")
                    val bytes = body.encodeToByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(status, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
                start()
            }
        }

        fun form(encoded: String?): Map<String, String> = encoded.orEmpty().split('&').filter { it.isNotEmpty() }.associate {
            val (k, v) = (it.split('=', limit = 2) + "").take(2)
            URLDecoder.decode(k, Charsets.UTF_8) to URLDecoder.decode(v, Charsets.UTF_8)
        }

        @JvmStatic
        @DynamicPropertySource
        fun garminProperties(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.garmin.client-id") { CLIENT_ID }
            registry.add("fitplatform.garmin.client-secret") { CLIENT_SECRET }
            registry.add("fitplatform.garmin.authorize-url") { "https://garmin-sign-in.test/oauth2Confirm" }
            registry.add("fitplatform.garmin.token-url") { "http://127.0.0.1:${tokenEndpoint.address.port}/oauth/token" }
            registry.add("fitplatform.garmin.redirect-uri") { REDIRECT }
            registry.add("fitplatform.security.token-encryption-key") {
                Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
            }
        }
    }
}
