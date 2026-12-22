package io.fitplatform.backend.integration

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.identity.UserRepository
import io.fitplatform.backend.integration.garmin.GarminConnectionService
import io.fitplatform.backend.integration.garmin.GarminKeys
import io.fitplatform.backend.integration.garmin.GarminProperties
import io.fitplatform.contracts.api.error.ErrorCodes
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.SimpleDriverDataSource
import java.time.Clock
import java.util.Base64
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the server does with each Garmin setup: none, part of one, or one without the encryption key. */
class GarminSettingsTest {
    // Never queried in these tests: a JdbcClient over a data source that isn't connected to anything.
    private val jdbc = JdbcClient.create(SimpleDriverDataSource())
    private val repo = IntegrationRepository(jdbc)
    private val key = Base64.getEncoder().encodeToString(ByteArray(32))
    private val full = GarminProperties(
        clientId = "id",
        authorizeUrl = "https://garmin-sign-in.test/authorize",
        tokenUrl = "https://garmin-sign-in.test/token",
        redirectUri = "https://api.fitplatform.test/callback",
    )

    private fun service(props: GarminProperties, tokenKey: String = key, allowed: List<String> = emptyList()): GarminConnectionService {
        val security = SecurityProperties(jwtSecret = "unused", tokenEncryptionKey = tokenKey, allowedEmails = allowed)
        return GarminConnectionService(props, security, repo, GarminKeys(props, security, UserRepository(jdbc), jdbc), Clock.systemUTC())
    }

    @Test
    fun `without a Garmin key the server starts, and connecting says Garmin isn't set up`() {
        val garmin = service(GarminProperties(), tokenKey = "")
        assertFalse(garmin.configured)
        val e = assertFailsWith<ApiException> { garmin.start(UUID.randomUUID()) }
        assertEquals(503, e.status.value())
        assertEquals(ErrorCodes.GARMIN_NOT_CONFIGURED, e.code)
    }

    @Test
    fun `a partial setup stops the server from starting, naming what's missing`() {
        val e = assertFailsWith<IllegalStateException> { service(full.copy(tokenUrl = "")) }
        assertTrue("GARMIN_TOKEN_URL" in e.message!!)
        assertFailsWith<IllegalStateException> { service(GarminProperties(clientSecret = "only-a-secret")) }
    }

    @Test
    fun `a personal key needs exactly one allowed email, and no other Garmin settings`() {
        val personal = GarminProperties(personalApiKey = "key")
        assertTrue(service(personal, tokenKey = "", allowed = listOf("", "owner@example.com")).configured)
        for (emails in listOf(emptyList(), listOf("a@example.com", "b@example.com"))) {
            val e = assertFailsWith<IllegalStateException> { service(personal, allowed = emails) }
            assertTrue("ALLOWED_EMAILS" in e.message!!)
        }
        assertFailsWith<IllegalStateException> { service(full.copy(personalApiKey = "key"), allowed = listOf("owner@example.com")) }
    }

    @Test
    fun `a full setup needs the token encryption key`() {
        val e = assertFailsWith<IllegalStateException> { service(full, tokenKey = "") }
        assertTrue("TOKEN_ENCRYPTION_KEY" in e.message!!)
        assertTrue(service(full).configured)
    }
}
