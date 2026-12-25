package io.fitplatform.shared

import io.fitplatform.domain.SessionState
import io.fitplatform.shared.ui.COVERED
import io.fitplatform.shared.ui.LightsFrame
import io.fitplatform.shared.ui.Passing
import io.fitplatform.shared.ui.passing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TownLightsTest {
    private val inside = SessionState.SignedIn("robin")
    private fun frames(way: Passing) = (0..50).map { LightsFrame(way, it / 50f) }

    @Test
    fun `only signing in and out move and not the app opening`() {
        assertEquals(Passing.IN, passing(SessionState.SignedOut, inside))
        assertEquals(Passing.OUT, passing(inside, SessionState.SignedOut))
        assertNull(passing(SessionState.Loading, inside))
        assertNull(passing(SessionState.Loading, SessionState.SignedOut))
        assertNull(passing(inside, inside))
    }

    @Test
    fun `signing in the lights go on and the page changes where nobody sees it`() {
        val f = frames(Passing.IN)
        assertEquals(0f to 0f, f.first().shade to f.first().lit)
        assertEquals(1f to 0f, LightsFrame(Passing.IN, COVERED).let { it.shade to it.up }, "nothing moves as it changes")
        f.zipWithNext().forEach { (a, b) -> assertTrue(b.lit >= a.lit && b.up >= a.up) }
        assertTrue(f.first { it.lit > 0f }.up > 0.5f, "houses before their lights")
        assertEquals(1f, f.last { it.shade == 1f }.lit, "all lit before the app shows")
        assertEquals(0f, f.last().shade)
    }

    @Test
    fun `signing out the page is covered at once and the lights go out before the next one shows`() {
        val f = frames(Passing.OUT)
        assertEquals(1f to 1f, f.first().shade to f.first().lit)
        f.zipWithNext().forEach { (a, b) -> assertTrue(b.lit <= a.lit && b.shade <= a.shade) }
        assertEquals(0f, f.last { it.shade == 1f }.lit)
        assertEquals(0f, f.last().shade)
    }
}
