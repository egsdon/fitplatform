package io.streethold.shared

import io.streethold.shared.GarminSignInResult.Connected
import io.streethold.shared.GarminSignInResult.Failed
import io.streethold.shared.GarminSignInResult.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppLinksTest {
    @Test
    fun theServersRedirectsAreRead() {
        assertEquals(Connected, AppLinks.parseGarmin("streethold://integrations/garmin?result=connected"))
        assertEquals(Failed(Reason.DENIED), AppLinks.parseGarmin("streethold://integrations/garmin?result=error&reason=denied"))
        assertEquals(Failed(Reason.EXPIRED), AppLinks.parseGarmin("streethold://integrations/garmin?result=error&reason=expired"))
        assertEquals(Failed(Reason.EXCHANGE_FAILED), AppLinks.parseGarmin("streethold://integrations/garmin?reason=exchange_failed&result=error"))
        assertEquals(Failed(Reason.PROVIDER_ERROR), AppLinks.parseGarmin("streethold://integrations/garmin?result=error&reason=provider_error"))
        assertEquals(Failed(Reason.NOT_CONFIGURED), AppLinks.parseGarmin("streethold://integrations/garmin?result=error&reason=not_configured"))
        assertEquals(Failed(Reason.UNKNOWN), AppLinks.parseGarmin("streethold://integrations/garmin?result=error&reason=something-new"))
        assertEquals(Failed(Reason.UNKNOWN), AppLinks.parseGarmin("streethold://integrations/garmin"))
    }

    @Test
    fun otherLinksAreLeftAlone() {
        assertNull(AppLinks.parseGarmin("streethold://integrations/garminx?result=connected"))
        assertNull(AppLinks.parseGarmin("https://example.test/integrations/garmin?result=connected"))
        assertNull(AppLinks.parseGarmin("streethold://somewhere-else"))
    }

    @Test
    fun aResultWaitsUntilShown() {
        assertFalse(AppLinks.handle("streethold://somewhere-else"))
        assertTrue(AppLinks.handle("streethold://integrations/garmin?result=connected"))
        assertEquals(Connected, AppLinks.garmin.value)
        AppLinks.garminShown()
        assertNull(AppLinks.garmin.value)
    }

    @Test
    fun anInviteWaitsUntilItIsUsed() {
        assertNull(AppLinks.parseInvite("https://example.test/invite/ABCD-1234"))
        assertNull(AppLinks.parseInvite("streethold://invite/"))
        assertNull(AppLinks.parseInvite("streethold://invite/" + "A".repeat(40)))
        assertEquals("ABCD-1234", AppLinks.parseInvite("streethold://invite/ABCD-1234?x=1"))
        assertTrue(AppLinks.handle("streethold://invite/ABCD-1234"))
        assertEquals("ABCD-1234", AppLinks.invite.value)
        AppLinks.inviteTaken()
        assertNull(AppLinks.invite.value)
    }
}
