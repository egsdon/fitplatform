package io.fitplatform.backend.friends

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.CheerRequest
import io.fitplatform.contracts.api.friends.CrewDto
import io.fitplatform.contracts.api.friends.CrewRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.NewCrewRequest
import io.fitplatform.contracts.api.friends.RivalRequest
import io.fitplatform.contracts.api.friends.RunSharingRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.time.toJavaInstant

class FriendsTogetherApiTest : IntegrationTest() {
    private fun friends(who: TokenResponse) = perform(get(ApiPaths.FRIENDS, who.accessToken)).decode<FriendsDto>()
    private fun befriend(a: TokenResponse, b: TokenResponse) {
        val code = perform(postAction(ApiPaths.FRIENDS_INVITES, a.accessToken)).decode<InviteDto>().code
        assertEquals(200, perform(post(ApiPaths.FRIENDS, AddFriendRequest(code), b.accessToken)).response.status)
    }
    private fun run(who: TokenResponse, at: Instant, meters: Double) =
        importFit(who.accessToken, FitFixtures.activity(FitFixtures.Spec(start = at.toJavaInstant(), distanceM = meters, speedMps = 10.0 / 3)))
    private fun rival(who: TokenResponse, id: String?) = perform(put(ApiPaths.FRIENDS_RIVAL, RivalRequest(id), who.accessToken))
    private fun crew(who: TokenResponse, id: String?) = perform(put(ApiPaths.FRIENDS_CREW, CrewRequest(id), who.accessToken))
    private fun cheer(who: TokenResponse, run: String, on: Boolean) = perform(put(ApiPaths.friendsCheer(run), CheerRequest(on), who.accessToken))

    @Test
    fun `a rival is a friend, compared week by week`() {
        val me = register(displayName = "Me")
        val ana = register(displayName = "Ana")
        val stranger = register(displayName = "Stranger")
        rival(me, ana.userId).problem(404)
        befriend(me, ana)
        rival(me, stranger.userId).problem(404)
        val now = Clock.System.now()
        run(ana, now, 5_000.0)
        run(me, now - 7.days, 8_000.0)
        run(ana, now - 14.days, 6_000.0)
        run(me, now - 21.days, 7_000.0)

        val r = assertNotNull(rival(me, ana.userId).decode<FriendsDto>().rival)
        assertEquals("Ana", r.name)
        assertEquals(0, r.yourPoints)
        assertTrue(r.points >= 25)
        assertEquals(2 to 1, r.weeksWon to r.weeksLost)
        assertNull(friends(ana).rival, "picked by one, not by both")

        assertNull(rival(me, null).decode<FriendsDto>().rival)
        rival(me, ana.userId)
        // It ends with the friendship, whoever ends that.
        perform(delete(ApiPaths.friend(me.userId), ana.accessToken))
        assertNull(friends(me).rival)
    }

    @Test
    fun `friends see and cheer only the runs someone shares`() {
        val me = register(displayName = "Me")
        val ana = register(displayName = "Ana")
        val stranger = register(displayName = "Stranger")
        befriend(me, ana)
        val now = Clock.System.now()
        run(ana, now, 5_000.0)
        run(ana, now - 20.days, 9_000.0)
        assertTrue(friends(me).runs.isEmpty(), "off until she turns it on")
        assertTrue(perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(true), ana.accessToken)).decode<FriendsDto>().sharesRuns)

        val seen = friends(me).runs.single()
        assertEquals("Ana", seen.name)
        assertEquals(5_000.0, assertNotNull(seen.distanceM), 60.0)
        cheer(stranger, seen.id, true).problem(404)
        cheer(me, seen.id, true)
        val cheered = cheer(me, seen.id, true).decode<FriendsDto>().runs.single()
        assertTrue(cheered.cheered)
        assertEquals(1, cheered.cheers, "once each")
        assertEquals(listOf("Me"), friends(ana).cheers.single().names)
        assertFalse(cheer(me, seen.id, false).decode<FriendsDto>().runs.single().cheered)
        assertTrue(friends(ana).cheers.isEmpty())

        perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(false), ana.accessToken))
        assertTrue(friends(me).runs.isEmpty())
        cheer(me, seen.id, true).problem(404)
    }

    @Test
    fun `a crew runs towards one goal and goes with its last runner`() {
        val me = register(displayName = "Me")
        val ana = register(displayName = "Ana")
        val stranger = register(displayName = "Stranger")
        befriend(me, ana)
        run(ana, Clock.System.now(), 5_000.0)
        for (d in listOf(7, 14, 21, 28)) run(me, Clock.System.now() - d.days, 10_000.0)

        assertEquals("name", perform(post(ApiPaths.FRIENDS_CREW, NewCrewRequest("  "), me.accessToken)).problem(400).fieldErrors.single().field)
        assertEquals("name", perform(post(ApiPaths.FRIENDS_CREW, NewCrewRequest("x".repeat(CrewDto.MAX_NAME + 1)), me.accessToken)).problem(400).fieldErrors.single().field)
        val crew = assertNotNull(perform(post(ApiPaths.FRIENDS_CREW, NewCrewRequest(" Night owls "), me.accessToken)).decode<FriendsDto>().crew)
        assertEquals("Night owls", crew.name)
        assertEquals(11_000.0, crew.goalM)

        crew(stranger, crew.id).problem(404)
        crew(ana, "nonsense").problem(404)
        val offered = friends(ana).crews.single()
        assertEquals("Night owls" to 1, offered.name to offered.runners)
        val both = assertNotNull(crew(ana, crew.id).decode<FriendsDto>().crew)
        // Mine is 10 km a week; hers begins at 5.
        assertEquals(16_000.0, both.goalM)
        assertEquals(5_000.0, both.doneM, 60.0)
        assertEquals(listOf("Ana", "Me"), both.members.map { it.name })
        assertTrue(both.members.first().you)

        assertNull(crew(me, null).decode<FriendsDto>().crew)
        assertEquals(listOf(crew.id), friends(me).crews.map { it.id }, "still there with Ana in it")
        crew(ana, null)
        assertTrue(friends(me).crews.isEmpty())
    }
}
