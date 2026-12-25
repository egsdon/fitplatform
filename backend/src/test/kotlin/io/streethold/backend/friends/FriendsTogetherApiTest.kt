package io.streethold.backend.friends

import io.streethold.backend.IntegrationTest
import io.streethold.backend.activity.FitFixtures
import io.streethold.backend.decode
import io.streethold.backend.delete
import io.streethold.backend.get
import io.streethold.backend.journey.decodePolyline
import io.streethold.backend.post
import io.streethold.backend.postAction
import io.streethold.backend.put
import io.streethold.contracts.api.ApiPaths
import io.streethold.contracts.api.activity.ActivityDetailDto
import io.streethold.contracts.api.auth.TokenResponse
import io.streethold.contracts.api.friends.AddFriendRequest
import io.streethold.contracts.api.friends.Audience
import io.streethold.contracts.api.friends.BattleAnswerRequest
import io.streethold.contracts.api.friends.BattleRequest
import io.streethold.contracts.api.friends.CheerRequest
import io.streethold.contracts.api.friends.CommentRequest
import io.streethold.contracts.api.friends.CrewBattleState
import io.streethold.contracts.api.friends.CrewDto
import io.streethold.contracts.api.friends.CrewRequest
import io.streethold.contracts.api.friends.FriendsDto
import io.streethold.contracts.api.friends.GhostDto
import io.streethold.contracts.api.friends.InviteDto
import io.streethold.contracts.api.friends.NewCrewRequest
import io.streethold.contracts.api.friends.PrivacyDto
import io.streethold.contracts.api.friends.ReplaysDto
import io.streethold.contracts.api.friends.RivalRequest
import io.streethold.contracts.api.friends.RunSharingRequest
import io.streethold.contracts.api.account.AgreeRequest
import io.streethold.contracts.api.account.Terms
import io.streethold.contracts.api.friends.PersonDto
import io.streethold.contracts.rank.Points
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class FriendsTogetherApiTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient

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
        run(ana, now - 30.days, 9_000.0)
        assertEquals(1, friends(me).runs.size, "a new account shows followers its runs")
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
    fun `the days friends ran this week, and nothing of who doesn't share`() {
        val me = register(displayName = "Me", timezone = "Europe/Rome")
        val ana = register(displayName = "Ana", timezone = "Pacific/Auckland")
        befriend(me, ana)
        // In Auckland the week begins half a day before Parma's; a run on its first morning counts for her Monday.
        val today = Clock.System.now().toLocalDateTime(TimeZone.of("Pacific/Auckland")).date
        val monday = Points.monday(today).atStartOfDayIn(TimeZone.of("Pacific/Auckland"))
        fun hers(at: Instant) = importFit(ana.accessToken, FitFixtures.activity(FitFixtures.Spec(start = at.toJavaInstant(), utcOffsetS = null, distanceM = 3_000.0)))
        hers(monday - 1.hours)
        val first = hers(monday)
        hers(monday + 1.hours)
        fun days(who: String) = friends(me).runners.single { it.name == who }.days
        assertEquals(listOf(1), days("Ana"))
        assertEquals(emptyList(), days("Me"))
        run(me, Clock.System.now(), 3_000.0)
        assertEquals(listOf(Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Rome")).date.dayOfWeek.isoDayNumber), days("Me"))

        // Taken out of the feed, a run isn't told this way either; the other one that day still is.
        fun hide(run: String) = jdbc.sql("update activity set hidden = true where id = :a").param("a", UUID.fromString(run)).update()
        hide(first)
        assertEquals(listOf(1), days("Ana"))
        jdbc.sql("update activity set hidden = true where user_id = (select user_id from activity where id = :a)").param("a", UUID.fromString(first)).update()
        assertEquals(emptyList(), days("Ana"))
        assertEquals(listOf(1), friends(ana).runners.single { it.you }.days)

        perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(false), ana.accessToken))
        assertNull(days("Ana"))
        assertEquals(listOf(1), friends(ana).runners.single { it.you }.days)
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

    private fun say(who: TokenResponse, run: String, text: String) = perform(post(ApiPaths.friendsRunComments(run), CommentRequest(text), who.accessToken))
    private fun share(who: TokenResponse, racing: Boolean?) = perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(true, racing), who.accessToken)).decode<FriendsDto>()

    @Test
    fun `comments are read by friends only, and the runner can take any away`() {
        val ana = register(displayName = "Ana")
        val me = register(displayName = "Me")
        val ben = register(displayName = "Ben")
        befriend(ana, me)
        befriend(ana, ben)
        run(ana, Clock.System.now(), 5_000.0)
        share(ana, null)
        val run = friends(me).runs.single()
        assertFalse(run.canRace)
        say(register(displayName = "Stranger"), run.id, "Hi").problem(404)
        assertEquals("text", say(me, run.id, " \n ").problem(400).fieldErrors.single().field)
        assertEquals("text", say(me, run.id, "x".repeat(141)).problem(400).fieldErrors.single().field)
        assertEquals("Wow, fast", say(me, run.id, " Wow,\n fast ").decode<FriendsDto>().runs.single().comments.single().text)
        say(ben, run.id, "Next time")
        say(ana, run.id, "Thanks")
        assertEquals(listOf("Me", "Ben", "Ana"), friends(ana).cheers.single().comments.map { it.name })
        assertEquals(listOf("Me" to true, "Ana" to false), friends(me).runs.single().comments.map { it.name to it.you }, "Ben is a stranger to me")

        val bens = friends(ana).cheers.single().comments[1].id
        perform(delete(ApiPaths.friendsComment(bens), me.accessToken)).problem(404)
        assertEquals(listOf("Me", "Ana"), perform(delete(ApiPaths.friendsComment(bens), ana.accessToken)).decode<FriendsDto>().cheers.single().comments.map { it.name })
        perform(delete(ApiPaths.friend(me.userId), ana.accessToken))
        assertEquals(listOf("Me", "Ana"), friends(ana).cheers.single().comments.map { it.name }, "what was said stays until she takes it away")
        say(me, run.id, "Still here?").problem(404)
    }

    @Test
    fun `where someone lives can't be worked out from their id`() {
        val me = register(displayName = "Me")
        // By chance one guess may come close to a home, but not each of them.
        val off = (1..4).map { n ->
            val ana = register(displayName = "Ana$n")
            befriend(ana, me)
            run(ana, ago(0, ana.accessToken).toKotlinInstant(), 5_200.0)
            share(ana, true)
            val seen = decodePolyline(perform(get(ApiPaths.friendsGhost(friends(me).runs.single { it.name == "Ana$n" }.id), me.accessToken)).decode<GhostDto>().line).first()
            // What the server did once: the same way off for an id, for whoever knows it. The home is where that circle ends at what is seen.
            val random = Random(UUID.fromString(ana.userId).leastSignificantBits)
            val way = random.nextDouble(2 * Math.PI)
            val far = random.nextDouble(100.0, 250.0)
            val guess = seen.first - (far * cos(way) + sqrt(400.0 * 400 - (far * sin(way)).let { it * it })) / 111_320
            abs(guess - 44.8) * 111_320
        }
        assertTrue(off.any { it > 15 }, "$off m from their homes")
    }

    @Test
    fun `followers see the map of a run without where it starts and ends, unless its runner minds`() {
        val ana = register(displayName = "Ana")
        val me = register(displayName = "Me")
        befriend(ana, me)
        val id = run(ana, Clock.System.now(), 5_200.0)
        fun privacy(runs: Audience, map: Boolean? = null) = perform(put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(runs, true, map = map), ana.accessToken)).decode<PrivacyDto>()
        assertEquals(true, privacy(Audience.FOLLOWERS).map)
        assertNull(friends(me).runs.single().line, "nobody told her yet that it shows")
        perform(put(ApiPaths.ME_TERMS, AgreeRequest(Terms.VERSION), ana.accessToken))
        val seen = decodePolyline(assertNotNull(friends(me).runs.single().line))
        val whole = decodePolyline(assertNotNull(perform(get(ApiPaths.activity(id), ana.accessToken)).decode<ActivityDetailDto>().summary.polyline))
        fun meters(a: Pair<Double, Double>, b: Pair<Double, Double>) = hypot((b.first - a.first) * 111_195, (b.second - a.second) * 111_195 * cos(Math.toRadians(a.first)))
        for (end in listOf(whole.first(), whole.last())) assertTrue(seen.all { meters(it, end) > 145 }, "too close to an end")
        assertTrue(seen.zipWithNext(::meters).sum() in 3_800.0..4_950.0, "the rest is there")
        privacy(Audience.EVERYONE)
        val stranger = register(displayName = "Stranger")
        assertNull(perform(get(ApiPaths.person(ana.userId), stranger.accessToken)).decode<PersonDto>().runs.single().line, "for followers alone")
        assertEquals(false, privacy(Audience.FOLLOWERS, map = false).map)
        assertEquals(false, privacy(Audience.FOLLOWERS).map, "left out, it stays")
        assertNull(friends(me).runs.single().line)
    }

    @Test
    fun `a run can be raced once its runner allows it, without where it starts and ends`() {
        val ana = register(displayName = "Ana")
        val me = register(displayName = "Me")
        befriend(ana, me)
        run(ana, Clock.System.now(), 5_200.0)
        run(ana, Clock.System.now() - 1.days, 1_500.0)
        assertFalse(share(ana, null).racing)
        val id = friends(me).runs.first().id
        fun ghost(who: TokenResponse) = perform(get(ApiPaths.friendsGhost(id), who.accessToken))
        ghost(me).problem(404)
        assertTrue(share(ana, true).racing)
        assertTrue(share(ana, null).racing, "left out, it stays")
        assertEquals(listOf(true, false), friends(me).runs.map { it.canRace })
        val g = ghost(me).decode<GhostDto>()
        val way = decodePolyline(g.line)
        assertEquals("Ana" to way.size, g.name to g.seconds.size)
        assertEquals(0, g.seconds.first())
        assertEquals(g.seconds, g.seconds.sorted())
        // At least 150 m are missing at each end; what is left is as fast as she ran it.
        val meters = way.zipWithNext { a, b -> hypot((b.first - a.first) * 111_195, (b.second - a.second) * 111_195 * cos(Math.toRadians(a.first))) }.sum()
        assertTrue(meters in 3_800.0..4_800.0, "$meters")
        assertEquals(10.0 / 3, meters / g.seconds.last(), 0.1)
        ghost(register(displayName = "Stranger")).problem(404)

        // Both ran it: the part of hers that may be seen, beside the same part of mine.
        val mine = run(me, Clock.System.now() - 2.days, 5_200.0)
        fun replays(who: TokenResponse, run: String) = perform(get(ApiPaths.activityReplays(run), who.accessToken))
        val r = replays(me, mine).decode<ReplaysDto>().replays.single()
        assertEquals("Ana" to id, r.name to r.runId)
        assertTrue(r.meters in 3_700..4_800, "${r.meters}")
        assertEquals(decodePolyline(r.yours.line).size, r.yours.seconds.size)
        assertEquals(r.meters / (10.0 / 3), r.theirs.seconds.last().toDouble(), 30.0)
        replays(ana, mine).problem(404)

        assertFalse(perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(false), ana.accessToken)).decode<FriendsDto>().racing)
        assertFalse(share(ana, null).racing, "hidden once, racing has to be allowed again")
    }

    @Test
    fun `two crews agree on a battle and the next week decides it`() {
        val me = register(displayName = "Me")
        val ana = register(displayName = "Ana")
        val cleo = register(displayName = "Cleo")
        befriend(me, ana)
        befriend(cleo, ana)
        fun start(who: TokenResponse, name: String) = perform(post(ApiPaths.FRIENDS_CREW, NewCrewRequest(name), who.accessToken)).decode<FriendsDto>().crew!!.id
        fun ask(who: TokenResponse, crew: String) = perform(post(ApiPaths.FRIENDS_BATTLES, BattleRequest(crew), who.accessToken))
        fun answer(who: TokenResponse, id: String, yes: Boolean) = perform(put(ApiPaths.friendsBattle(id), BattleAnswerRequest(yes), who.accessToken))
        val hers = start(ana, "Birds")
        ask(me, hers).problem(404)
        val mine = start(me, "Owls")
        val cleos = start(cleo, "Cats")
        assertEquals(listOf("Birds"), friends(me).opponents.map { it.name }, "Cleo is no friend of mine")
        ask(me, cleos).problem(404)

        val asked = ask(me, hers).decode<FriendsDto>()
        assertEquals("Birds" to CrewBattleState.ASKED, asked.battles.single().let { it.name to it.state })
        assertTrue(asked.opponents.isEmpty())
        val invited = friends(ana).battles.single()
        assertEquals("Owls" to CrewBattleState.INVITED, invited.name to invited.state)
        answer(me, invited.id, true).problem(404)
        assertTrue(answer(me, invited.id, false).decode<FriendsDto>().battles.isEmpty())

        ask(me, hers)
        ask(cleo, hers)
        // Asked back is a yes.
        val coming = ask(ana, mine).decode<FriendsDto>().battles
        assertEquals(listOf("Cats" to CrewBattleState.INVITED, "Owls" to CrewBattleState.COMING), coming.map { it.name to it.state })
        assertEquals(DayOfWeek.MONDAY, coming.last().monday!!.dayOfWeek)
        assertEquals(409, answer(ana, coming.first().id, true).response.status)

        // As if it had been last week: she ran twice her goal, I half of mine.
        val monday = Points.monday(Clock.System.now().toLocalDateTime(TimeZone.UTC).date)
        fun moveTo(weeks: Int) = jdbc.sql("update crew_battle set monday = :m, share = null, other_share = null where id = :id")
            .param("m", monday.minus(DatePeriod(days = 7 * weeks)).toJavaLocalDate()).param("id", UUID.fromString(coming.last().id)).update()
        val noon = monday.minus(DatePeriod(days = 5)).atStartOfDayIn(TimeZone.UTC) + 12.hours
        run(ana, noon, 12_000.0)
        run(me, noon, 3_000.0)
        moveTo(1)
        val done = friends(me).battles.single()
        assertEquals(CrewBattleState.DONE, done.state)
        assertEquals(0.5, done.share, 0.02)
        assertEquals(2.0, done.otherShare, 0.03)
        assertEquals(listOf("Birds"), friends(me).opponents.map { it.name }, "again next week?")
        moveTo(0)
        assertEquals(CrewBattleState.RUNNING to 0.0, friends(me).battles.single().let { it.state to it.share })
        // A crew that is gone takes its battles along.
        crew(ana, null)
        assertTrue(friends(me).battles.isEmpty())
    }
}
