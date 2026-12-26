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
import io.streethold.contracts.api.auth.TokenResponse
import io.streethold.contracts.api.friends.CheerRequest
import io.streethold.contracts.api.friends.CommentRequest
import io.streethold.contracts.api.friends.NoticeKind
import io.streethold.contracts.api.friends.NoticesDto
import io.streethold.contracts.api.friends.NoticesSeenRequest
import io.streethold.contracts.api.news.NewsDto
import io.streethold.contracts.api.safety.BlockRequest
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NoticesTest : IntegrationTest() {
    private fun notices(who: TokenResponse) = perform(get(ApiPaths.NOTICES, who.accessToken)).decode<NoticesDto>().notices
    private fun told(who: TokenResponse) = notices(who).map { it.kind to it.person.name }
    private fun unread(who: TokenResponse) = perform(get(ApiPaths.NEWS, who.accessToken)).decode<NewsDto>().unread
    private fun follow(who: TokenResponse, whom: TokenResponse) = assertEquals(200, perform(putAction(ApiPaths.personFollow(whom.userId), who.accessToken)).response.status)
    private fun accept(who: TokenResponse, whom: TokenResponse) = assertEquals(200, perform(putAction(ApiPaths.peopleRequest(whom.userId), who.accessToken)).response.status)
    private fun like(who: TokenResponse, run: String, on: Boolean = true) = assertEquals(200, perform(put(ApiPaths.friendsCheer(run), CheerRequest(on), who.accessToken)).response.status)
    private fun say(who: TokenResponse, run: String, text: String) = assertEquals(200, perform(post(ApiPaths.friendsRunComments(run), CommentRequest(text), who.accessToken)).response.status)
    private fun run(who: TokenResponse) =
        importFit(who.accessToken, FitFixtures.activity(FitFixtures.Spec(start = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS))))

    @Test
    fun `whatever someone does with another is told, and counted until it is seen`() {
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        assertEquals(0, unread(ana))
        follow(ben, ana)
        assertEquals(listOf(NoticeKind.ASK to "Ben"), told(ana))
        assertEquals(1, unread(ana))
        accept(ana, ben)
        assertEquals(emptyList(), told(ana), "answered")
        assertEquals(listOf(NoticeKind.ACCEPTED to "Ana"), told(ben))

        val run = run(ana)
        like(ben, run)
        say(ben, run, "Well run")
        assertEquals(listOf(NoticeKind.COMMENT to "Ben", NoticeKind.LIKE to "Ben"), told(ana))
        notices(ana).first().let { assertEquals(listOf<Any?>("Well run", run, true), listOf(it.text, it.run, it.new)) }
        assertEquals(2, unread(ana))

        // Only what was looked at counts as seen.
        val (comment, liked) = notices(ana)
        fun seen(until: kotlin.time.Instant) = assertEquals(204, perform(put(ApiPaths.NOTICES, NoticesSeenRequest(until), ana.accessToken)).response.status)
        seen(liked.at)
        assertEquals(1, unread(ana))
        seen(comment.at)
        assertEquals(0, unread(ana))
        seen(liked.at)
        assertEquals(0, unread(ana), "never unseen again")
        assertTrue(notices(ana).none { it.new })
        assertEquals(2, notices(ana).size)

        // An answer under her own run goes to who wrote there, and one's own words are no news.
        say(ana, run, "Thanks")
        assertEquals(NoticeKind.REPLY to "Ana", told(ben).first())
        assertEquals(2, notices(ana).size)

        like(ben, run, on = false)
        assertEquals(listOf(NoticeKind.COMMENT to "Ben"), told(ana), "taken back")
    }

    @Test
    fun `an answer is gone with the right to see the run, and all with a block`() {
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        follow(ben, ana)
        accept(ana, ben)
        val run = run(ana)
        say(ben, run, "Hello")
        say(ana, run, "Hi")
        assertEquals(listOf(NoticeKind.REPLY, NoticeKind.ACCEPTED), notices(ben).map { it.kind })
        perform(delete(ApiPaths.personFollower(ben.userId), ana.accessToken))
        assertEquals(emptyList(), notices(ben))
        assertEquals(1, notices(ana).size)
        perform(post(ApiPaths.SAFETY_BLOCKS, BlockRequest(ben.userId), ana.accessToken))
        assertEquals(emptyList(), notices(ana))
        assertEquals(0, unread(ana))
    }
}
