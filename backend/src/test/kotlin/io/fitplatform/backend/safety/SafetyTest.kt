package io.fitplatform.backend.safety

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.account.AccountDto
import io.fitplatform.contracts.api.account.AgreeRequest
import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.safety.BlockRequest
import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.contracts.api.safety.ReportRequest
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SafetyTest : IntegrationTest() {
    private fun befriend(a: TokenResponse, b: TokenResponse): Int {
        val code = perform(postAction(ApiPaths.FRIENDS_INVITES, a.accessToken)).decode<InviteDto>().code
        return perform(post(ApiPaths.FRIENDS, AddFriendRequest(code), b.accessToken)).response.status
    }

    private fun friends(who: TokenResponse) = perform(get(ApiPaths.FRIENDS, who.accessToken)).decode<FriendsDto>().runners.filterNot { it.you }

    @Test
    fun `whoever is blocked is gone for both, and can't come back`() {
        val a = register(displayName = "Ann")
        val b = register(displayName = "Bob")
        assertEquals(200, befriend(a, b))
        assertEquals(1, friends(a).size)
        val blocked = perform(post(ApiPaths.SAFETY_BLOCKS, BlockRequest(b.userId), a.accessToken)).decode<List<BlockedDto>>()
        assertEquals(listOf(BlockedDto(b.userId, "Bob")), blocked)
        assertTrue(friends(a).isEmpty() && friends(b).isEmpty())
        assertEquals(400, befriend(a, b))
        assertEquals(400, befriend(b, a))
        assertTrue(perform(get(ApiPaths.SAFETY_BLOCKS, b.accessToken)).decode<List<BlockedDto>>().isEmpty(), "they aren't told")
        // Only whoever blocked can take it back.
        perform(delete(ApiPaths.safetyBlock(a.userId), b.accessToken))
        assertEquals(400, befriend(a, b))
        assertTrue(perform(delete(ApiPaths.safetyBlock(b.userId), a.accessToken)).decode<List<BlockedDto>>().isEmpty())
        assertEquals(200, befriend(a, b))
        perform(post(ApiPaths.SAFETY_BLOCKS, BlockRequest(a.userId), a.accessToken)).problem(404)
    }

    @Test
    fun `reports need someone real, and words that are theirs`() {
        val a = register()
        val b = register()
        assertEquals(204, perform(post(ApiPaths.SAFETY_REPORTS, ReportRequest(b.userId, reason = ReportReason.FAKE), a.accessToken)).response.status)
        perform(post(ApiPaths.SAFETY_REPORTS, ReportRequest(b.userId, UUID.randomUUID().toString(), ReportReason.RUDE), a.accessToken)).problem(404)
        perform(post(ApiPaths.SAFETY_REPORTS, ReportRequest(UUID.randomUUID().toString(), reason = ReportReason.RUDE), a.accessToken)).problem(404)
    }

    @Test
    fun `rude names are refused, innocent ones that contain one aren't`() {
        perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(uniqueEmail(), "correct horse battery", "B1tch", "UTC"))).problem(400)
        assertTrue(Decent.allows("Scunthorpe spices, a retarded clock"))
        assertFalse(Decent.allows("you wh0res!"))
    }

    @Test
    fun `terms are agreed to once, in a version there is`() {
        val a = register()
        fun account() = perform(get(ApiPaths.ME_ACCOUNT, a.accessToken)).decode<AccountDto>()
        assertEquals(0, account().termsVersion)
        perform(put(ApiPaths.ME_TERMS, AgreeRequest(Terms.VERSION + 1), a.accessToken)).problem(400)
        assertEquals(Terms.VERSION, perform(put(ApiPaths.ME_TERMS, AgreeRequest(Terms.VERSION), a.accessToken)).decode<AccountDto>().termsVersion)
        assertEquals(Terms.VERSION, account().termsVersion)
    }

    @Test
    fun `the legal pages are open to anyone, filled in and closed to scripts`() {
        for (page in listOf(Terms.TERMS, Terms.PRIVACY, Terms.RULES, Terms.DELETE_ACCOUNT)) {
            val res = perform(get(page)).response
            assertEquals(200, res.status, page)
            assertTrue("<h1>" in res.contentAsString && "{{" !in res.contentAsString && "**" !in res.contentAsString, page)
            assertTrue("default-src 'none'" in res.getHeader("Content-Security-Policy")!!)
        }
        assertTrue("""<a href="/legal/privacy">privacy policy</a>""" in perform(get(Terms.TERMS)).response.contentAsString)
    }
}
