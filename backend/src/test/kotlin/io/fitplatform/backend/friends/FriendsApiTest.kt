package io.fitplatform.backend.friends

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.toJavaInstant
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** On a server that takes only its owner's email, as the real one does. */
class FriendsApiTest : IntegrationTest() {
    private fun invite(token: String) = perform(postAction(ApiPaths.FRIENDS_INVITES, token)).decode<InviteDto>()
    private fun friends(token: String) = perform(get(ApiPaths.FRIENDS, token)).decode<FriendsDto>()
    private fun signUp(name: String, code: String?) =
        perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(uniqueEmail(), "correct horse battery", name, "Europe/Belgrade", code)))
    private fun FriendsDto.names() = runners.map { it.name }.toSet()

    @Test
    fun `the owner's code lets one person in and makes them friends`() {
        val owner = register(email = OWNER, displayName = "Owner").accessToken
        assertEquals("inviteCode", signUp("Stranger", null).problem(403).also { assertEquals(ErrorCodes.REGISTRATION_CLOSED, it.code) }.fieldErrors.single().field)
        assertEquals("inviteCode", signUp("Guesser", "ABCD-EFGH").problem(400).fieldErrors.single().field)

        val code = invite(owner)
        assertTrue(code.opensAccount)
        val res = signUp("Ana", code.code.lowercase().replace("-", " "))
        assertEquals(201, res.response.status, res.response.contentAsString)
        val ana = res.decode<TokenResponse>().accessToken
        assertEquals(setOf("Owner", "Ana"), friends(owner).names())
        assertEquals(setOf("Owner", "Ana"), friends(ana).names())
        assertEquals("inviteCode", signUp("Second", code.code).problem(400).fieldErrors.single().field, "a code works once")

        // Ana's own codes make friends, but don't open this server to more people.
        val hers = invite(ana)
        assertFalse(hers.opensAccount)
        assertEquals("inviteCode", signUp("Friend of a friend", hers.code).problem(400).fieldErrors.single().field)
        assertEquals("OWN_CODE", perform(post(ApiPaths.FRIENDS, AddFriendRequest(hers.code), ana)).problem(400).fieldErrors.single().code)

        val ben = signUp("Ben", invite(owner).code).decode<TokenResponse>().accessToken
        assertEquals(setOf("Owner", "Ana", "Ben"), perform(post(ApiPaths.FRIENDS, AddFriendRequest(hers.code), ben)).decode<FriendsDto>().names())
        assertEquals("code", perform(post(ApiPaths.FRIENDS, AddFriendRequest(hers.code), owner)).problem(400).fieldErrors.single().field)

        // Points count for friends; nobody else's list has them.
        importFit(ana, FitFixtures.activity(FitFixtures.Spec(start = Clock.System.now().toJavaInstant(), distanceM = 5200.0, speedMps = 10.0 / 3)))
        val list = friends(ben).runners
        assertEquals("Ana", list.first().name)
        assertTrue(list.first().weekPoints >= 26 && list.first().points >= list.first().weekPoints)
        assertEquals(listOf("Ben"), list.filter { it.you }.map { it.name })

        val anaId = list.first().id
        assertEquals(setOf("Owner", "Ben"), perform(delete(ApiPaths.friend(anaId), ben)).decode<FriendsDto>().names())
        assertEquals(setOf("Owner", "Ana"), friends(ana).names(), "it ends for both")
        perform(delete(ApiPaths.friend(anaId), ben)).problem(404)
    }

    companion object {
        private const val OWNER = "owner-of-friends@example.com"

        @JvmStatic
        @DynamicPropertySource
        fun allowlist(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.security.allowed-emails") { OWNER }
        }
    }
}
