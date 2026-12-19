package io.fitplatform.backend.push

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A server without push keys: the default test setup. */
class PushOffTest : IntegrationTest() {

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var transports: List<PushTransport>

    @Test
    fun `without keys, both platforms are off and push addresses aren't kept`() {
        assertTrue(transports.none { it.enabled })
        val me = register()
        val res = perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, "a1".repeat(32)), me.accessToken))
        assertEquals(204, res.response.status, res.response.contentAsString)
        val stored = jdbc.sql("select count(*) from push_device where user_id = :u").param("u", java.util.UUID.fromString(me.userId))
            .query(Long::class.java).single()
        assertEquals(0, stored)
    }

    @Test
    fun `half of Apple's settings stops the server from starting`() {
        val partial = PushProperties(apns = PushProperties.Apns(keyId = "ABC123DEFG"))
        val e = assertThrows<IllegalStateException> { ApnsSender(partial, Clock.systemUTC()) }
        assertTrue("APNS_TEAM_ID" in e.message.orEmpty())
        assertFalse(ApnsSender(PushProperties(), Clock.systemUTC()).enabled)
        assertFalse(FcmSender(PushProperties(), Clock.systemUTC()).enabled)
    }
}
