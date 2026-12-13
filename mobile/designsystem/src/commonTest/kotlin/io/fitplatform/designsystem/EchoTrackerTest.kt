package io.fitplatform.designsystem

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EchoTrackerTest {

    @Test
    fun laggingEchoesNeverOverwriteNewerTyping() {
        val t = EchoTracker()
        t.sent("a"); t.sent("ab"); t.sent("abc")
        // The owner's state catches up one value at a time while the field already shows "abc".
        assertFalse(t.isExternalChange("a", current = "abc"))
        assertFalse(t.isExternalChange("ab", current = "abc"))
        assertFalse(t.isExternalChange("abc", current = "abc"))
    }

    @Test
    fun conflatedEchoesAreConsumedTogether() {
        val t = EchoTracker()
        t.sent("a"); t.sent("ab"); t.sent("abc")
        assertFalse(t.isExternalChange("abc", current = "abc"))
        // "ab" was skipped by conflation; a later reset to "ab" is now a genuine external change.
        assertTrue(t.isExternalChange("ab", current = "abc"))
    }

    @Test
    fun externalResetIsApplied() {
        val t = EchoTracker()
        t.sent("secret")
        assertFalse(t.isExternalChange("secret", current = "secret"))
        assertTrue(t.isExternalChange("", current = "secret"))
    }

    @Test
    fun matchingValueIsNotAChange() {
        assertFalse(EchoTracker().isExternalChange("same", current = "same"))
    }
}
