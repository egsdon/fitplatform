package io.fitplatform.backend.integration

import io.fitplatform.backend.integration.garmin.Pkce
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PkceTest {
    @Test
    fun `the challenge is RFC 7636's own example`() {
        // RFC 7636, Appendix B.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun `verifiers are 43 unreserved characters and differ`() {
        val a = Pkce.codeVerifier()
        assertEquals(43, a.length)
        assertTrue(a.all { it.isLetterOrDigit() || it in "-._~" })
        assertNotEquals(a, Pkce.codeVerifier())
        assertNotEquals(Pkce.state(), Pkce.state())
    }
}
