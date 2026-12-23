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
import io.fitplatform.contracts.api.friends.BetAnswerRequest
import io.fitplatform.contracts.api.friends.BetRequest
import io.fitplatform.contracts.api.friends.BetState
import io.fitplatform.contracts.api.friends.CrewRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.LiveAnswerDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveCheerRequest
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.friends.NewCrewRequest
import io.fitplatform.contracts.api.friends.RelayRequest
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class FriendGamesApiTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

    private fun friends(who: TokenResponse) = perform(get(ApiPaths.FRIENDS, who.accessToken)).decode<FriendsDto>()
    private fun befriend(a: TokenResponse, b: TokenResponse) {
        val code = perform(postAction(ApiPaths.FRIENDS_INVITES, a.accessToken)).decode<InviteDto>().code
        assertEquals(200, perform(post(ApiPaths.FRIENDS, AddFriendRequest(code), b.accessToken)).response.status)
    }
    private fun run(who: TokenResponse, at: Instant, meters: Double, mps: Double = 10.0 / 3) =
        importFit(who.accessToken, FitFixtures.activity(FitFixtures.Spec(start = at.toJavaInstant(), distanceM = meters, speedMps = mps, pauseAtM = null)))
    private val now get() = Clock.System.now()

    @Test
    fun `friends see a run while it goes on, and its runner hears them`() {
        val me = register(displayName = "Me")
        val ana = register(displayName = "Ana")
        val stranger = register(displayName = "Stranger")
        befriend(me, ana)
        val start = now
        fun update(m: Double, s: Int, heard: Long = 0, at: Instant = start, done: Boolean = false) = perform(post(ApiPaths.FRIENDS_LIVE, LiveUpdateRequest(at, m, s, heard, done), me.accessToken))
        fun shout(who: TokenResponse, cheer: LiveCheer) = perform(post(ApiPaths.friendsLiveCheers(me.userId), LiveCheerRequest(cheer), who.accessToken))
        shout(ana, LiveCheer.GO).problem(404)
        assertTrue(update(100.0, 30).decode<LiveAnswerDto>().cheers.isEmpty())
        val seen = friends(ana).live.single()
        assertEquals(Triple("Me", 100.0, 30), Triple(seen.name, seen.distanceM, seen.seconds))
        assertTrue(friends(me).live.isEmpty() && friends(stranger).live.isEmpty())
        shout(stranger, LiveCheer.GO).problem(404)
        assertEquals(4, shout(ana, LiveCheer.GO).decode<FriendsDto>().live.single().cheersLeft)
        shout(ana, LiveCheer.COFFEE)
        val heard = update(200.0, 60).decode<LiveAnswerDto>().cheers
        assertEquals(listOf("Ana" to LiveCheer.GO, "Ana" to LiveCheer.COFFEE), heard.map { it.name to it.cheer })
        assertEquals(heard.drop(1), update(300.0, 90, heard.first().n).decode<LiveAnswerDto>().cheers, "sent again until the phone has them")
        assertTrue(update(300.0, 90, heard.last().n).decode<LiveAnswerDto>().cheers.isEmpty())
        repeat(3) { shout(ana, LiveCheer.GO) }
        shout(ana, LiveCheer.GO).problem(409)
        // The next run starts without them.
        assertTrue(update(10.0, 5, at = now + 1.minutes).decode<LiveAnswerDto>().cheers.isEmpty())
        assertEquals(5, friends(ana).live.single().cheersLeft)
        jdbc.sql("update live_run set updated_at = now() - interval '11 minutes' where user_id = :u").param("u", UUID.fromString(me.userId)).update()
        assertTrue(friends(ana).live.isEmpty(), "a phone that went quiet")
        update(20.0, 9, at = now + 1.minutes)
        update(20.0, 9, done = true)
        assertTrue(friends(ana).live.isEmpty())
        update(-1.0, 0).problem(400)
    }

    @Test
    fun `a relay goes from runner to runner and adds up their legs`() {
        val all = listOf(register(displayName = "Ana"), register(displayName = "Ben"), register(displayName = "Cleo"))
        val (ana, ben, cleo) = all
        befriend(ana, ben)
        befriend(ana, cleo)
        fun start(who: TokenResponse, leg: Int) = perform(post(ApiPaths.FRIENDS_RELAY, RelayRequest(leg), who.accessToken))
        start(ana, 5_000).problem(404)
        val crew = perform(post(ApiPaths.FRIENDS_CREW, NewCrewRequest("Owls"), ana.accessToken)).decode<FriendsDto>().crew!!.id
        start(ana, 5_000).problem(409)
        for (r in listOf(ben, cleo)) perform(put(ApiPaths.FRIENDS_CREW, CrewRequest(crew), r.accessToken))
        start(ana, 4_000).problem(400)
        val relay = assertNotNull(start(ana, 5_000).decode<FriendsDto>().relay)
        assertEquals(setOf("Ana", "Ben", "Cleo"), relay.legs.map { it.name }.toSet())
        assertEquals(0 to 0, relay.at to relay.seconds)
        start(ben, 1_000).problem(409)

        // As if it had begun two days ago.
        jdbc.sql("update crew_relay set started_at = :t").param("t", java.time.OffsetDateTime.now().minusDays(2)).update()
        val order = relay.legs.map { leg -> all[listOf("Ana", "Ben", "Cleo").indexOf(leg.name)] }
        val begun = now - 2.days + 1.hours
        run(order[1], begun, 5_200.0) // before the baton came
        run(order[0], begun + 1.minutes, 3_000.0) // too short
        run(order[0], begun + 2.hours, 5_200.0)
        val one = friends(ana).relay!!
        assertEquals(1, one.at)
        assertEquals(1_500.0, one.legs[0].seconds!!.toDouble(), 5.0)
        // The second leaves the crew: the baton goes past them.
        perform(put(ApiPaths.FRIENDS_CREW, CrewRequest(null), order[1].accessToken))
        assertEquals(listOf(relay.legs[0].name, relay.legs[2].name), friends(order[2]).relay!!.legs.map { it.name })
        run(order[2], begun + 5.hours, 5_200.0, mps = 4.0)
        val done = friends(order[0]).relay!!
        assertTrue(done.done)
        assertEquals(2_750.0, done.seconds.toDouble(), 10.0)
        assertNull(friends(order[1]).relay)

        assertEquals(1_000, start(order[0], 1_000).decode<FriendsDto>().relay!!.legM)
        assertNull(perform(delete(ApiPaths.FRIENDS_RELAY, order[2].accessToken)).decode<FriendsDto>().relay)
        perform(delete(ApiPaths.FRIENDS_RELAY, order[2].accessToken)).problem(404)
    }

    @Test
    fun `whoever runs the distance first wins a bet and the other wears a badge`() {
        val me = register(displayName = "Me")
        val ana = register(displayName = "Ana")
        val stranger = register()
        befriend(me, ana)
        val today = now.toLocalDateTime(TimeZone.of("Europe/Belgrade")).date
        val until = today.plus(DatePeriod(days = 3))
        fun ask(who: TokenResponse, friend: String, m: Int = 10_000, day: kotlinx.datetime.LocalDate = until) = perform(post(ApiPaths.FRIENDS_BETS, BetRequest(friend, m, day), who.accessToken))
        fun answer(who: TokenResponse, id: String, yes: Boolean) = perform(put(ApiPaths.friendsBet(id), BetAnswerRequest(yes), who.accessToken))
        ask(me, stranger.userId).problem(404)
        ask(me, ana.userId, 100).problem(400)
        ask(me, ana.userId, day = today.plus(DatePeriod(days = 15))).problem(400)
        val asked = ask(me, ana.userId).decode<FriendsDto>().bets.single()
        assertEquals("Ana" to BetState.ASKED, asked.name to asked.state)
        ask(ana, me.userId).problem(409)
        assertEquals(BetState.INVITED, friends(ana).bets.single().state)
        answer(me, asked.id, true).problem(404)
        assertTrue(answer(ana, asked.id, false).decode<FriendsDto>().bets.isEmpty())

        val bet = ask(me, ana.userId).decode<FriendsDto>().bets.single()
        run(ana, now - 5.hours, 9_000.0) // before she said yes
        assertEquals(BetState.RUNNING, answer(ana, bet.id, true).decode<FriendsDto>().bets.single().state)
        answer(ana, bet.id, false).problem(404)
        fun take(ago: Int, ends: Int) = jdbc.sql("update bet set taken_at = :t, ends_at = :e where id = :b").param("t", java.time.OffsetDateTime.now().minusHours(ago.toLong())).param("e", java.time.OffsetDateTime.now().plusHours(ends.toLong())).param("b", UUID.fromString(bet.id)).update()
        take(ago = 4, ends = 40)
        run(me, now - 3.hours, 6_000.0)
        val on = friends(me).bets.single()
        assertEquals(BetState.RUNNING, on.state)
        assertEquals(6_000.0, on.yourM, 60.0)
        assertEquals(0.0, on.theirM)
        run(me, now - 1.hours, 4_500.0)
        assertEquals(BetState.WON, friends(me).bets.single().state)
        val lost = friends(ana)
        assertEquals(BetState.LOST, lost.bets.single().state)
        assertNotNull(lost.runners.single { it.you }.badge)
        assertNull(lost.runners.single { !it.you }.badge)
        assertEquals(BetState.ASKED, ask(ana, me.userId).decode<FriendsDto>().bets.first().state, "she wants it back")

        // Nobody got there in time: both wear one, for a week.
        take(ago = 100, ends = -90)
        assertEquals(BetState.BOTH_LOST, friends(me).bets.last().state)
        assertTrue(friends(me).runners.all { it.badge != null })
        take(ago = 400, ends = -169)
        assertTrue(friends(me).runners.all { it.badge == null })
        assertEquals(1, friends(me).bets.size)
    }
}
