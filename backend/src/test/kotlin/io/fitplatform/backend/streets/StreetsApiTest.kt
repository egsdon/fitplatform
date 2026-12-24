package io.fitplatform.backend.streets

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.journey.Cities
import io.fitplatform.backend.plus.PlusService
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.put
import io.fitplatform.backend.safety.Blocks
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetSharingRequest
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TakenStreetDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaInstant
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient

class StreetsApiTest : IntegrationTest() {
    @Autowired private lateinit var service: StreetsService
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var repo: StreetsRepository
    @Autowired private lateinit var activities: ActivityRepository
    @Autowired private lateinit var cities: Cities
    @Autowired private lateinit var source: StreetSource
    @Autowired private lateinit var props: StreetsProperties
    @Autowired private lateinit var clock: java.time.Clock
    @Autowired private lateinit var profiles: ProfileRepository
    @Autowired private lateinit var blocks: Blocks
    @Autowired private lateinit var plus: PlusService

    /** Other tests' runners run in the same town. */
    @BeforeEach
    fun nobodyPlays() {
        jdbc.sql("update user_profile set share_streets = false").update()
    }

    private fun streets(token: String) = perform(get(ApiPaths.STREETS, token)).decode<TownStreetsDto>()

    @Test
    fun `the town's streets are looked up once, and each run lights up those it was first to run`() {
        jdbc.sql("delete from town_streets").update()
        val token = register().accessToken
        assertTrue(perform(get(ApiPaths.STREET_ROUTES, token).param("meters", "8000")).decode<StreetRoutesDto>().routes.isEmpty())
        assertEquals(StreetsStatus.NO_RUNS, streets(token).status)
        val first = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = Instant.parse("2026-12-01T06:30:00Z"))))
        val waiting = streets(token)
        assertEquals(StreetsStatus.LOOKING to "Belgrade", waiting.status to waiting.town)

        // Busy: asked again two minutes later, not before.
        val now = Clock.System.now() + 1.minutes
        FakeStreets.asked.clear()
        FakeStreets.busy = true
        service.lookUp(now)
        FakeStreets.busy = false
        service.lookUp(now)
        assertEquals(StreetsStatus.LOOKING, streets(token).status)
        assertEquals(1, FakeStreets.asked.size)
        service.lookUp(now + 2.minutes)
        service.lookUp(now + 5.hours)
        assertEquals(2, FakeStreets.asked.size, "once it is here, never again")
        assertTrue("around:5000,44.8" in FakeStreets.asked.last(), FakeStreets.asked.last())

        // 5.2 km straight north along one street, which is 6.7 km long.
        val s = streets(token)
        assertEquals(StreetsStatus.READY, s.status)
        assertTrue(s.ranM in 5_100..5_300, "${s.ranM}")
        assertTrue(s.totalM > 60_000 && s.ran.size == 1 && s.left.isNotEmpty())
        assertEquals(s.copy(left = emptyList()), perform(get(ApiPaths.STREETS, token).param("left", "false")).decode<TownStreetsDto>(), "the rest is half of it, and only one page draws it")
        assertEquals(22 to 1, s.streets to s.streetsRan)
        assertEquals(1, s.runs.single().newStreets)
        assertEquals(listOf(first to s.ranM), s.runs.map { it.activityId to it.newM })
        assertEquals(s.ranM to 1, s.runs.single().let { it.ranM to it.streetsRan })

        // A loop through the others.
        val loops = perform(get(ApiPaths.STREET_ROUTES, token).param("meters", "8000")).decode<StreetRoutesDto>().routes
        assertTrue(loops.isNotEmpty() && loops.all { it.meters in 7_000..9_000 && it.newM > it.meters / 2 }, "${loops.map { it.meters to it.newM }}")
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(get(ApiPaths.STREET_ROUTES, token).param("meters", "100")).problem(400).code)

        // The same way again adds nothing; without the first, it was the first.
        val again = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = Instant.parse("2026-12-03T06:30:00Z"))))
        assertEquals(s.runs, streets(token).runs)
        perform(delete(ApiPaths.activity(first), token))
        assertEquals(listOf(again), streets(token).runs.map { it.activityId })
    }

    @Test
    fun `a street is yours for thirty days, brighter with each day, and says when it goes`() {
        jdbc.sql("delete from town_streets").update()
        val token = register().accessToken
        val now = Clock.System.now()
        fun runAgo(days: Int) = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (now - days.days).toJavaInstant())))
        runAgo(40)
        streets(token)
        service.lookUp(Clock.System.now() + 1.minutes)
        val gone = streets(token).territory!!
        assertEquals(0 to 0, gone.heldM to gone.streets)
        assertTrue(gone.held.isEmpty() && streets(token).ran.isNotEmpty())

        runAgo(27)
        val fading = streets(token).territory!!
        assertEquals(1, fading.streets)
        assertEquals(streets(token).ranM, fading.heldM)
        assertEquals(listOf(2), fading.fading.map { it.daysLeft })
        assertTrue(fading.often.isEmpty())

        runAgo(5)
        runAgo(2)
        val often = streets(token).territory!!
        assertTrue(often.fading.isEmpty())
        assertEquals(often.held, often.often)
    }

    @Test
    fun `who plays holds the streets they ran on most days, and never shows where they start or end`() {
        jdbc.sql("delete from town_streets").update()
        val a = register(displayName = "Ana").accessToken
        val b = register(displayName = "Ben").accessToken
        val c = register(displayName = "Cleo").accessToken
        val now = Clock.System.now()
        fun runAgo(token: String, days: Int, meters: Double = 5200.0, mps: Double = 10.0 / 3) =
            importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (now - days.days).toJavaInstant(), distanceM = meters, speedMps = mps)))
        fun share(token: String, on: Boolean) = perform(put(ApiPaths.STREETS_SHARING, StreetSharingRequest(on), token)).decode<TownStreetsDto>().territory!!
        runAgo(a, 9)
        streets(a)
        service.lookUp(Clock.System.now() + 1.minutes)
        val alone = streets(a).territory!!
        val took = runAgo(b, 3)
        runAgo(b, 2, meters = 3000.0)
        runAgo(c, 1)
        runAgo(b, 1, mps = 9.0) // a drive

        // Off, no one is seen; Cleo never plays.
        assertTrue(!alone.sharing && alone.others.isEmpty() && alone.heldM > 5_000)
        assertEquals(emptyList(), share(a, true).others)
        val ben = share(b, true)
        val ana = streets(a).territory!!
        // Ben ran all of it on more days than Ana.
        assertEquals(listOf("Ana" to 0), ben.others.map { it.name to it.heldM })
        assertTrue(ben.heldM > 5_000)
        assertEquals(listOf("Ben"), ana.others.map { it.name })
        // His first run took it all from her: he hears of every area, she of those she may see, both by the day.
        val his3 = ben.news.single { it.runId == took }
        assertEquals(null, his3.by)
        // Near where she starts and ends he isn't told that it was hers.
        assertTrue(his3.areas.size > 5 && his3.areas.count { it.from == "Ana" } > 3 && his3.areas.all { it.from == "Ana" || it.from == null }, "$his3")
        val hers = ana.news.single()
        assertEquals(hers.areas.size, hers.areas.distinctBy { it.id }.size)
        assertEquals(Triple("Ben", null, his3.day), Triple(hers.by, hers.runId, hers.day))
        assertTrue(hers.areas.isNotEmpty() && hers.areas.size < his3.areas.size && hers.areas.all { it.from == null })
        assertTrue(alone.news.isEmpty(), "nine days ago is no news")
        // One more run draws her level, and being there last takes it.
        assertEquals(1, ben.names.size)
        assertEquals(emptyList(), ana.names)
        assertEquals(Triple(ben.names.single(), "Ben", 1), ana.toTake.single().let { Triple(it.name, it.owner, it.days) })
        // Near where he starts and ends Ben isn't seen, so there it stays Ana's to her.
        assertTrue(ana.heldM in 300..2_400, "${ana.heldM}")
        assertTrue(ana.heldM + ana.others.single().heldM in alone.heldM - 100..alone.heldM + 100, "${ana.heldM} + ${ana.others.single().heldM} of ${alone.heldM}")
        // Areas: only streets one of them ran are anyone's, and what each holds adds up.
        assertTrue(alone.areas.any { it.yours } && alone.areas.any { !it.yours && it.owner == null })
        val bens = ben.areas.filter { it.yours }
        assertTrue(bens.size > 5, "${bens.size}")
        assertTrue(bens.all { it.heldM >= AreaDto.MIN_M && it.heldM == it.yoursM && it.heldM <= it.totalM })
        // Ana ran it all once and Ben once or twice: her next run takes the street.
        assertTrue(bens.all { it.atRisk } && bens.flatMap { it.streets }.any { it.yours && it.threat == "Ana" && it.daysLeft != null })
        val his = ana.areas.filter { it.owner == 0 }
        assertEquals(ana.others.single().areas, his.size)
        assertTrue(his.isNotEmpty() && his.size < bens.size, "not where he starts and ends")
        assertTrue(his.flatMap { it.streets }.any { it.owner == 0 && it.days == 1 && !it.yours })
        // A way to take one: from where she starts, along what isn't hers.
        val way = perform(get(ApiPaths.STREET_ROUTES, a).param("area", his.first().id)).decode<StreetRoutesDto>().routes.single()
        assertTrue(way.newM in 200..way.meters, "$way")
        assertTrue(perform(get(ApiPaths.STREET_ROUTES, a).param("area", "nowhere")).decode<StreetRoutesDto>().routes.isEmpty())
        assertEquals(alone, share(a, false))
        assertTrue(streets(b).territory!!.others.isEmpty())
    }

    private fun count(table: String, activity: String) = jdbc.sql("select count(*) from $table where activity_id = :a").param("a", UUID.fromString(activity)).query(Int::class.java).single()

    /** With nothing in its memory, as after a restart. */
    private fun restarted() = StreetsService(repo, activities, cities, source, props, clock, profiles, blocks, plus)

    @Test
    fun `what a run did in town is worked out once, and goes with it`() {
        jdbc.sql("delete from town_streets").update()
        val token = register().accessToken
        val run = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (Clock.System.now() - 2.days).toJavaInstant())))
        streets(token)
        service.lookUp(Clock.System.now() + 1.minutes)
        val before = streets(token)
        assertEquals(1, count("run_streets", run))
        // Its recording isn't read again.
        jdbc.sql("delete from activity_stream where activity_id = :a and metric in ('LAT', 'LNG')").param("a", UUID.fromString(run)).update()
        val user = jdbc.sql("select user_id from activity where id = :a").param("a", UUID.fromString(run)).query { rs, _ -> rs.uuid("user_id") }.single()
        assertEquals(before, restarted().of(user))
        perform(delete(ApiPaths.activity(run), token))
        assertEquals(0, count("run_streets", run))
    }

    @Test
    fun `players of other towns are not looked at, until most of their runs start here`() {
        jdbc.sql("delete from town_streets").update()
        val ana = register(displayName = "Ana").accessToken
        val ben = register(displayName = "Ben").accessToken
        fun runAgo(token: String, days: Int) = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (Clock.System.now() - days.days).toJavaInstant())))
        fun others() = streets(ana).territory!!.others.map { it.name }
        runAgo(ana, 2)
        val away = runAgo(ben, 5)
        jdbc.sql("update activity set start_lat = 48.2085, start_lng = 16.3721 where id = :a").param("a", UUID.fromString(away)).update()
        for (token in listOf(ana, ben)) perform(put(ApiPaths.STREETS_SHARING, StreetSharingRequest(true), token))
        service.lookUp(Clock.System.now() + 1.minutes)

        val here = cities.nearest(44.8125, 20.4612).id
        assertEquals(emptyList(), others())
        assertEquals(listOf("Ana"), service.players(here).map { it.name })
        assertEquals(0, count("run_streets", away))

        val back = listOf(3, 1).map { runAgo(ben, it) }
        assertEquals(listOf("Ben"), others())
        // Without those runs he is back in the other town.
        back.forEach { perform(delete(ApiPaths.activity(it), ben)) }
        assertEquals(emptyList(), others())
        // Without any run he is nowhere.
        perform(delete(ApiPaths.activity(away), ben))
        assertEquals(emptyList(), others())
    }

    /** Blocks of 556 by 197 m where the test runs are, and each side of a block is a street of its own. Runs go north. */
    private fun shortStreets() {
        jdbc.sql("delete from town_streets").update()
        val city = cities.nearest(44.8125, 20.4612).id
        val north = (0..8).flatMap { i -> (0..11).map { k -> Street("North $i $k", listOf(44.79 + k * 0.005 to 20.44 + i * 0.0025, 44.795 + k * 0.005 to 20.44 + i * 0.0025)) } }
        val across = (0..12).flatMap { k -> (0..7).map { i -> Street("Across $k $i", listOf(44.79 + k * 0.005 to 20.44 + i * 0.0025, 44.79 + k * 0.005 to 20.4425 + i * 0.0025)) } }
        repo.want(city, Clock.System.now())
        repo.save(city, north + across, Clock.System.now())
    }

    private fun runAgo(token: String, days: Int) = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = (Clock.System.now() - days.days).toJavaInstant())))
    private fun play(token: String) = perform(put(ApiPaths.STREETS_SHARING, StreetSharingRequest(true), token))
    private fun loops(token: String, loose: Boolean) =
        perform(get(ApiPaths.STREET_ROUTES, token).param("meters", "5000").param("loose", "$loose")).decode<StreetRoutesDto>().routes

    @Test
    fun `a street about to go is loose, and a loop that saves it says so`() {
        shortStreets()
        val token = register().accessToken
        runAgo(token, 28)
        val loose = streets(token).territory!!.loose
        assertTrue(loose.size in 7..9 && loose.all { it.daysLeft == 1 && it.threat == null && it.name.startsWith("North") }, "$loose")
        // The sign stands on the street, nearest to where the runs start: in its south.
        assertTrue(loose.all { l -> l.name.substringAfterLast(' ').toInt().let { k -> l.lat in 44.79 + k * 0.005..44.7925 + k * 0.005 } }, "$loose")

        assertTrue(loose.all { l -> l.lines.isNotEmpty() && l.lines == street(token, l.name).decode<StreetDto>().lines }, "$loose")

        val loop = loops(token, loose = true).first()
        assertTrue(loop.saves.size >= 2 && loop.saves.all { name -> loose.any { it.name == name } }, "${loop.saves}")
        // Each of them is on the way, and what is new is still what was never run.
        assertTrue(loop.streets.map { it.name }.containsAll(loop.saves), "${loop.streets}")
        assertTrue(loop.meters in 4_400..5_600 && loop.newM in 1..loop.meters - 500 * loop.saves.size, "${loop.meters} ${loop.newM}")

        // Run it again, and nothing is loose: the loop goes where they haven't been.
        runAgo(token, 2)
        assertEquals(emptyList(), streets(token).territory!!.loose)
        val new = loops(token, loose = true)
        assertTrue(new.isNotEmpty() && new.all { it.saves.isEmpty() && it.newM > it.meters / 2 }, "$new")
        assertEquals(loops(token, loose = false), new)
    }

    @Test
    fun `a rival one run away makes a street loose, and only a run that helps saves it`() {
        shortStreets()
        val (ana, ben) = listOf("Ana", "Ben").map { register(displayName = it).accessToken }
        listOf(10, 5).forEach { runAgo(ana, it) }
        runAgo(ben, 8)
        listOf(ana, ben).forEach(::play)
        // Two days against one: Ben's next run draws level and takes it, unless Ana runs first.
        val loose = streets(ana).territory!!.loose
        assertTrue(loose.size in 3..8 && loose.all { it.threat == "Ben" && it.daysLeft == 24 }, "$loose")
        // Not where he starts: nothing tells her that he runs there.
        assertTrue(loose.none { it.name == "North 4 2" }, "$loose")
        assertEquals(emptyList(), streets(ben).territory!!.loose)
        assertTrue(loops(ana, loose = true).first().saves.isNotEmpty())

        // Level, one more run leaves him one run away: that saves nothing, and isn't said.
        runAgo(ben, 7)
        assertTrue(streets(ana).territory!!.loose.isNotEmpty())
        assertTrue(loops(ana, loose = true).all { it.saves.isEmpty() })
    }

    private fun street(token: String, name: String) = perform(get(ApiPaths.STREET, token).param("name", name))

    @Test
    fun `a street tells your days, and of others only how many runs decide it`() {
        shortStreets()
        val (ana, ben) = listOf("Ana", "Ben").map { register(displayName = it).accessToken }
        listOf(1, 3).forEach { runAgo(ana, it) }
        runAgo(ben, 2)
        listOf(ana, ben).forEach(::play)
        // One in the middle: where he starts and ends she wouldn't hear of him.
        val name = "North 4 7"
        val hers = street(ana, name).decode<StreetDto>()
        assertEquals(listOf(1, 3) to true, hers.days to hers.yours)
        assertEquals(Triple("Ben", 1, 28), Triple(hers.rival, hers.rivalNeeds, hers.daysLeft))
        assertTrue(hers.meters in 540..570 && hers.lines.size == 1 && hers.owner == null && hers.needs == 0, "$hers")

        val his = street(ben, name).decode<StreetDto>()
        assertEquals(listOf(2) to false, his.days to his.yours)
        assertEquals(Triple("Ana", 0, 1), Triple(his.owner, his.slot, his.needs))
        assertTrue(his.daysLeft == null && his.rival == null && his.rivalNeeds == null, "nothing of her days: $his")

        val nobodys = street(ana, "Across 5 0").decode<StreetDto>()
        assertEquals(StreetDto("Across 5 0", nobodys.lines, nobodys.meters, needs = 1), nobodys)
        assertEquals(404, street(ana, "Nowhere").response.status)
        assertEquals(404, street(register().accessToken, name).response.status)
    }

    @Test
    fun `a run tells the streets it took and those it saved`() {
        shortStreets()
        val (ana, ben) = listOf("Ana", "Ben").map { register(displayName = it).accessToken }
        fun did(token: String, run: String) = perform(get(ApiPaths.runStreets(run), token)).decode<RunStreetsDto>()
        val first = runAgo(ana, 31)
        // 28 days later, so they had one day left.
        val saving = runAgo(ana, 3)
        val hers = did(ana, saving)
        assertTrue(hers.took.isEmpty() && hers.saved.size in 7..9, "$hers")
        assertEquals(RunStreetsDto(), did(ana, first), "too long ago to tell")

        // Ben draws level on the way she ran twice with his second run; the one before took only what was nobody's.
        listOf(ana, ben).forEach(::play)
        runAgo(ana, 2)
        val one = runAgo(ben, 1)
        val two = runAgo(ben, 0)
        assertTrue(did(ben, one).took.none { it.from == "Ana" }, "${did(ben, one)}")
        val took = did(ben, two)
        assertTrue((4..8).all { k -> TakenStreetDto("North 4 $k", 557, "Ana") in took.took } && took.saved.isEmpty(), "$took")
        // Where she starts he isn't told whose it was.
        assertTrue(took.took.none { it.name == "North 4 2" && it.from != null }, "$took")
        // Someone who plays for themself took them from nobody.
        val cleo = register(displayName = "Cleo").accessToken
        val own = runAgo(cleo, 1)
        assertTrue(did(cleo, own).took.let { t -> t.size in 7..9 && t.all { it.from == null } })

        assertEquals(404, perform(get(ApiPaths.runStreets(two), ana)).response.status)
        assertEquals(404, perform(get(ApiPaths.runStreets(UUID.randomUUID().toString()), ana)).response.status)
    }
}
