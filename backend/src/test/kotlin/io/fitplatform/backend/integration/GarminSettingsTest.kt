package io.fitplatform.backend.integration

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.integration.garmin.GarminConnectionService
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
    private val repo = IntegrationRepository(JdbcClient.create(SimpleDriverDataSource()))
    private val key = Base64.getEncoder().encodeToString(ByteArray(32))
    private val full = GarminProperties(
        clientId = "id",
        authorizeUrl = "https://garmin-sign-in.test/authorize",
        tokenUrl = "https://garmin-sign-in.test/token",
        redirectUri = "https://api.fitplatform.test/callback",
    )

    private fun service(props: GarminProperties, tokenKey: String = key) =
        GarminConnectionService(props, SecurityProperties(jwtSecret = "unused", tokenEncryptionKey = tokenKey), repo, Clock.systemUTC())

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
    fun `a full setup needs the token encryption key`() {
        val e = assertFailsWith<IllegalStateException> { service(full, tokenKey = "") }
        assertTrue("TOKEN_ENCRYPTION_KEY" in e.message!!)
        assertTrue(service(full).configured)
    }
}
