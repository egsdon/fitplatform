package io.fitplatform.backend

import io.fitplatform.contracts.api.error.ErrorCodes
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Serializable
data class ProbeRequest(val note: String)

@Serializable
data class ProbeResponse(val count: Int, val note: String)

/** A non-idempotent endpoint (it counts calls), only present in tests. */
@RestController
class IdempotencyProbeController {
    val calls = AtomicInteger()
    val failNext = AtomicBoolean(false)

    @PostMapping("/api/v1/test/probe")
    fun probe(@RequestBody req: ProbeRequest): ProbeResponse {
        if (failNext.getAndSet(false)) error("simulated crash")
        return ProbeResponse(calls.incrementAndGet(), req.note)
    }
}

class IdempotencyTest : IntegrationTest() {

    @Autowired
    private lateinit var probe: IdempotencyProbeController

    private val path = "/api/v1/test/probe"

    @Test
    fun `retrying with the same key replays the first response without running it again`() {
        val token = register().accessToken
        val key = UUID.randomUUID().toString()
        val before = probe.calls.get()

        val first = perform(post(path, ProbeRequest("a"), token).header("Idempotency-Key", key))
        val retry = perform(post(path, ProbeRequest("a"), token).header("Idempotency-Key", key))

        assertEquals(200, first.response.status)
        assertEquals(before + 1, probe.calls.get(), "handler ran exactly once")
        assertEquals(first.response.contentAsString, retry.response.contentAsString)
        assertEquals(200, retry.response.status)
        assertEquals("true", retry.response.getHeader("Idempotent-Replayed"))
        assertNull(first.response.getHeader("Idempotent-Replayed"))
    }

    @Test
    fun `reusing a key for a different body is rejected`() {
        val token = register().accessToken
        val key = UUID.randomUUID().toString()
        perform(post(path, ProbeRequest("a"), token).header("Idempotency-Key", key))
        val reused = perform(post(path, ProbeRequest("b"), token).header("Idempotency-Key", key))
        assertEquals(ErrorCodes.IDEMPOTENCY_KEY_REUSED, reused.problem(422).code)
    }

    @Test
    fun `keys are scoped per user`() {
        val key = UUID.randomUUID().toString()
        val before = probe.calls.get()
        perform(post(path, ProbeRequest("a"), register().accessToken).header("Idempotency-Key", key))
        perform(post(path, ProbeRequest("a"), register().accessToken).header("Idempotency-Key", key))
        assertEquals(before + 2, probe.calls.get())
    }

    @Test
    fun `a server error is not stored, so the same key can be retried`() {
        val token = register().accessToken
        val key = UUID.randomUUID().toString()
        probe.failNext.set(true)
        val crashed = perform(post(path, ProbeRequest("a"), token).header("Idempotency-Key", key))
        assertEquals(500, crashed.response.status)

        val retry = perform(post(path, ProbeRequest("a"), token).header("Idempotency-Key", key))
        assertEquals(200, retry.response.status)
        assertNull(retry.response.getHeader("Idempotent-Replayed"))
    }

    @Test
    fun `requests without a key are not deduplicated`() {
        val token = register().accessToken
        val before = probe.calls.get()
        perform(post(path, ProbeRequest("a"), token))
        perform(post(path, ProbeRequest("a"), token))
        assertEquals(before + 2, probe.calls.get())
    }
}
