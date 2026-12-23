package io.fitplatform.shared

import io.fitplatform.shared.GarminSignInResult.Connected
import io.fitplatform.shared.GarminSignInResult.Failed
import io.fitplatform.shared.GarminSignInResult.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppLinksTest {
    @Test
    fun theServersRedirectsAreRead() {
        assertEquals(Connected, AppLinks.parseGarmin("fitplatform://integrations/garmin?result=connected"))
        assertEquals(Failed(Reason.DENIED), AppLinks.parseGarmin("fitplatform://integrations/garmin?result=error&reason=denied"))
        assertEquals(Failed(Reason.EXPIRED), AppLinks.parseGarmin("fitplatform://integrations/garmin?result=error&reason=expired"))
        assertEquals(Failed(Reason.EXCHANGE_FAILED), AppLinks.parseGarmin("fitplatform://integrations/garmin?reason=exchange_failed&result=error"))
        assertEquals(Failed(Reason.PROVIDER_ERROR), AppLinks.parseGarmin("fitplatform://integrations/garmin?result=error&reason=provider_error"))
        assertEquals(Failed(Reason.NOT_CONFIGURED), AppLinks.parseGarmin("fitplatform://integrations/garmin?result=error&reason=not_configured"))
        assertEquals(Failed(Reason.UNKNOWN), AppLinks.parseGarmin("fitplatform://integrations/garmin?result=error&reason=something-new"))
        assertEquals(Failed(Reason.UNKNOWN), AppLinks.parseGarmin("fitplatform://integrations/garmin"))
    }

    @Test
    fun otherLinksAreLeftAlone() {
        assertNull(AppLinks.parseGarmin("fitplatform://integrations/garminx?result=connected"))
        assertNull(AppLinks.parseGarmin("https://example.test/integrations/garmin?result=connected"))
        assertNull(AppLinks.parseGarmin("fitplatform://somewhere-else"))
    }

    @Test
    fun aResultWaitsUntilShown() {
        assertFalse(AppLinks.handle("fitplatform://somewhere-else"))
        assertTrue(AppLinks.handle("fitplatform://integrations/garmin?result=connected"))
        assertEquals(Connected, AppLinks.garmin.value)
        AppLinks.garminShown()
        assertNull(AppLinks.garmin.value)
    }

    @Test
    fun anInviteWaitsUntilItIsUsed() {
        assertNull(AppLinks.parseInvite("https://example.test/invite/ABCD-1234"))
        assertNull(AppLinks.parseInvite("fitplatform://invite/"))
        assertNull(AppLinks.parseInvite("fitplatform://invite/" + "A".repeat(40)))
        assertEquals("ABCD-1234", AppLinks.parseInvite("fitplatform://invite/ABCD-1234?x=1"))
        assertTrue(AppLinks.handle("fitplatform://invite/ABCD-1234"))
        assertEquals("ABCD-1234", AppLinks.invite.value)
        AppLinks.inviteTaken()
        assertNull(AppLinks.invite.value)
    }
}
