package io.streethold.backend.friends

import io.streethold.backend.IntegrationTest
import io.streethold.backend.activity.FitFixtures
import io.streethold.backend.decode
import io.streethold.backend.delete
import io.streethold.backend.get
import io.streethold.backend.post
import io.streethold.backend.put
import io.streethold.backend.putAction
import io.streethold.contracts.api.ApiPaths
import io.streethold.contracts.api.activity.ActivityChangeRequest
import io.streethold.contracts.api.auth.TokenResponse
import io.streethold.contracts.api.friends.Audience
import io.streethold.contracts.api.friends.CheerRequest
import io.streethold.contracts.api.friends.CommentRequest
import io.streethold.contracts.api.friends.FollowRule
import io.streethold.contracts.api.friends.FollowState
import io.streethold.contracts.api.friends.FriendsDto
import io.streethold.contracts.api.friends.PeopleDto
import io.streethold.contracts.api.friends.PersonDto
import io.streethold.contracts.api.friends.PrivacyDto
import io.streethold.contracts.api.friends.RunSharingRequest
import io.streethold.contracts.api.safety.BlockRequest
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeopleTest : IntegrationTest() {
    private fun find(who: TokenResponse, q: String) = perform(get(ApiPaths.PEOPLE, who.accessToken).param("q", q)).decode<PeopleDto>().people
    private fun page(who: TokenResponse, id: String) = perform(get(ApiPaths.person(id), who.accessToken)).decode<PersonDto>()
    private fun follow(who: TokenResponse, id: String) = perform(putAction(ApiPaths.personFollow(id), who.accessToken)).decode<PersonDto>()
    private fun requests(who: TokenResponse) = perform(get(ApiPaths.PEOPLE_REQUESTS, who.accessToken)).decode<PeopleDto>().people
    private fun accept(who: TokenResponse, id: String) = assertEquals(200, perform(putAction(ApiPaths.peopleRequest(id), who.accessToken)).response.status)
    private fun privacy(who: TokenResponse, runs: Audience, findable: Boolean = true, follow: FollowRule? = null) = perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(runs, findable, follow = follow), who.accessToken)).decode<PrivacyDto>()
    private fun friends(who: TokenResponse) = perform(get(ApiPaths.FRIENDS, who.accessToken)).decode<FriendsDto>()
    private fun run(who: TokenResponse) = importFit(who.accessToken, FitFixtures.activity(FitFixtures.Spec(start = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS))))

    @Test
    fun `someone is found by the start of any name, with or without accents`() {
        val me = register(displayName = "Zed Quarrel")
        val her = register(displayName = "Zoë Quintessa")
        assertEquals(listOf(her.userId), find(me, "zoe").map { it.id })
        assertEquals(listOf(her.userId), find(me, "QUINT").map { it.id })
        assertEquals(emptyList(), find(me, "uint"), "only from the start of a word")
        assertEquals(emptyList(), find(me, "z"), "too little to go by")
        assertEquals(emptyList(), find(me, "%%"))
        assertEquals(emptyList(), find(me, "quarrel"), "not oneself")
        privacy(her, Audience.FOLLOWERS, findable = false)
        assertEquals(emptyList(), find(me, "zoe"))
    }

    @Test
    fun `following waits for a yes, and two who follow each other are friends`() {
        val me = register(displayName = "Asker")
        val ana = register(displayName = "Ana")
        val run = run(ana)
        assertEquals(FollowState.ASKED, follow(me, ana.userId).person.follow)
        page(me, ana.userId).let {
            assertFalse(it.open)
            assertNull(it.points)
            assertEquals(emptyList(), it.runs)
            assertEquals(0, it.followers)
        }
        perform(get(ApiPaths.personFollowers(ana.userId), me.accessToken)).problem(404)
        assertEquals(emptyList(), friends(me).runs)
        assertTrue(page(ana, me.userId).asksYou)
        assertEquals(listOf(me.userId), requests(ana).map { it.id })
        // Only the one asked can answer.
        perform(putAction(ApiPaths.peopleRequest(ana.userId), me.accessToken)).problem(404)

        accept(ana, me.userId)
        page(me, ana.userId).let {
            assertTrue(it.open)
            assertNotNull(it.points)
            assertEquals(listOf(run), it.runs.map { r -> r.id })
            assertEquals(1, it.followers)
        }
        assertEquals(listOf(run), friends(me).runs.map { it.id })
        assertEquals(ana.userId, friends(me).runs.single().by)
        assertEquals(1, friends(me).runners.size, "following alone makes no friends")
        assertEquals(listOf(me.userId), perform(get(ApiPaths.personFollowers(ana.userId), me.accessToken)).decode<PeopleDto>().people.map { it.id })

        follow(ana, me.userId)
        accept(me, ana.userId)
        assertEquals(setOf("Asker", "Ana"), friends(me).runners.map { it.name }.toSet())
        assertEquals(2, friends(ana).runners.size)

        // Either way round it ends the friendship, and only that way of following.
        assertEquals(200, perform(delete(ApiPaths.personFollower(me.userId), ana.accessToken)).response.status)
        assertEquals(1, friends(me).runners.size)
        assertEquals(emptyList(), friends(me).runs)
        assertTrue(page(me, ana.userId).person.followsYou)
        assertEquals(FollowState.NONE, page(me, ana.userId).person.follow)
    }

    @Test
    fun `everyone, followers or nobody see the runs`() {
        val me = register(displayName = "Looker")
        val ana = register(displayName = "Shown")
        val run = run(ana)
        privacy(ana, Audience.EVERYONE, follow = FollowRule.ANYONE)
        // Without following: on the page, not in the feed.
        assertEquals(listOf(run), page(me, ana.userId).runs.map { it.id })
        assertEquals(emptyList(), friends(me).runs)
        assertEquals(200, perform(put(ApiPaths.friendsCheer(run), CheerRequest(true), me.accessToken)).response.status)
        assertEquals(200, perform(post(ApiPaths.friendsRunComments(run), CommentRequest("Hello"), me.accessToken)).response.status)
        friends(ana).cheers.single().let {
            assertEquals(listOf("Looker"), it.names)
            assertEquals(listOf("Hello"), it.comments.map { c -> c.text })
        }
        // Another onlooker doesn't read a stranger, and racing is for friends.
        val other = register()
        perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(true, racing = true), ana.accessToken))
        page(other, ana.userId).runs.single().let {
            assertEquals(emptyList(), it.comments)
            assertFalse(it.canRace)
        }
        perform(get(ApiPaths.friendsGhost(run), other.accessToken)).problem(404)
        assertEquals(FollowState.FOLLOWING, follow(me, ana.userId).person.follow, "no yes needed")
        assertEquals(listOf(run), friends(me).runs.map { it.id })

        // One run alone, hidden and shown again.
        fun hide(on: Boolean) = assertEquals(200, perform(put(ApiPaths.activity(run), ActivityChangeRequest("Mine", hidden = on), ana.accessToken)).response.status)
        hide(true)
        assertEquals(emptyList(), friends(me).runs)
        assertEquals(emptyList(), page(me, ana.userId).runs)
        perform(put(ApiPaths.friendsCheer(run), CheerRequest(true), me.accessToken)).problem(404)
        hide(false)
        assertEquals(listOf(run), friends(me).runs.map { it.id })

        privacy(ana, Audience.ME)
        assertEquals(emptyList(), friends(me).runs)
        assertEquals(emptyList(), page(other, ana.userId).runs)
        assertFalse(page(other, ana.userId).open)
    }

    @Test
    fun `of a private account a stranger sees the name alone, until let in`() {
        val me = register(displayName = "Stranger")
        val ana = register(displayName = "Private")
        val ben = register()
        val run = run(ana)
        follow(ben, ana.userId)
        accept(ana, ben.userId)
        assertTrue(page(me, ana.userId).private, "a new account is")
        fun nothing() = page(me, ana.userId).let {
            assertEquals(listOf<Any?>("Private", false, 0, 0, null, null, 0), listOf(it.person.name, it.open, it.followers, it.following, it.points, it.held, it.runs.size))
            perform(get(ApiPaths.personFollowers(ana.userId), me.accessToken)).problem(404)
            perform(put(ApiPaths.friendsCheer(run), CheerRequest(true), me.accessToken)).problem(404)
        }
        nothing()
        assertEquals(FollowState.ASKED, follow(me, ana.userId).person.follow)
        nothing()
        accept(ana, me.userId)
        page(me, ana.userId).let {
            assertEquals(listOf<Any?>(true, 2, listOf(run)), listOf(it.open, it.followers, it.runs.map { r -> r.id }))
        }
        val open = perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(Audience.FOLLOWERS, true, follow = FollowRule.ASK).closed(false), ana.accessToken)).decode<PrivacyDto>()
        assertFalse(open.closed())
        val other = register()
        page(other, ana.userId).let { assertEquals(listOf<Any?>(true, false, 2, 1), listOf(it.open, it.private, it.followers, it.runs.size)) }
    }

    @Test
    fun `opening up lets in those who waited`() {
        val me = register()
        val ana = register()
        follow(me, ana.userId)
        privacy(ana, Audience.EVERYONE)
        assertEquals(FollowState.ASKED, page(me, ana.userId).person.follow, "who sees the runs says nothing about following")
        assertEquals(FollowRule.ANYONE, privacy(ana, Audience.EVERYONE, follow = FollowRule.ANYONE).follow)
        assertEquals(FollowState.FOLLOWING, page(me, ana.userId).person.follow)
        assertEquals(emptyList(), requests(ana))
    }

    @Test
    fun `whoever follows by themselves is news, whoever was let in isn't`() {
        val me = register(displayName = "New")
        val ben = register(displayName = "Asked")
        val ana = register()
        fun news() = perform(get(ApiPaths.PEOPLE_REQUESTS, ana.accessToken)).decode<PeopleDto>().newFollowers.map { it.id }
        follow(ben, ana.userId)
        accept(ana, ben.userId)
        assertEquals(emptyList(), news())
        privacy(ana, Audience.FOLLOWERS, follow = FollowRule.ANYONE)
        assertEquals(FollowState.FOLLOWING, follow(me, ana.userId).person.follow)
        assertEquals(listOf(me.userId), news())
    }

    @Test
    fun `nobody new follows someone who wants none, those there stay`() {
        val me = register()
        val ben = register()
        val ana = register()
        follow(ben, ana.userId)
        accept(ana, ben.userId)
        privacy(ana, Audience.FOLLOWERS, follow = FollowRule.NOBODY)
        assertFalse(page(me, ana.userId).canFollow)
        perform(putAction(ApiPaths.personFollow(ana.userId), me.accessToken)).problem(409)
        assertEquals(FollowState.FOLLOWING, follow(ben, ana.userId).person.follow)
        assertTrue(page(ben, ana.userId).open)
    }

    @Test
    fun `whoever is blocked finds, sees and follows nothing`() {
        val me = register(displayName = "Blocked Xavier")
        val ana = register(displayName = "Blocker Xenia")
        privacy(ana, Audience.EVERYONE)
        follow(me, ana.userId)
        perform(post(ApiPaths.SAFETY_BLOCKS, BlockRequest(me.userId), ana.accessToken))
        for ((who, id) in listOf(me to ana.userId, ana to me.userId)) {
            perform(get(ApiPaths.person(id), who.accessToken)).problem(404)
            perform(putAction(ApiPaths.personFollow(id), who.accessToken)).problem(404)
            perform(get(ApiPaths.personFollowing(id), who.accessToken)).problem(404)
        }
        assertEquals(emptyList(), find(me, "xenia"))
        assertEquals(emptyList(), perform(get(ApiPaths.personFollowing(me.userId), me.accessToken)).decode<PeopleDto>().people)
    }

    @Test
    fun `nobody follows themselves or no one`() {
        val me = register()
        perform(putAction(ApiPaths.personFollow(me.userId), me.accessToken)).problem(404)
        perform(putAction(ApiPaths.personFollow("00000000-0000-0000-0000-000000000000"), me.accessToken)).problem(404)
        assertTrue(page(me, me.userId).open)
    }
}
