package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.LiveAnswerDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveHeardDto
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.plan.HeartRateZoneDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.RouteStreetDto
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.OpenRecording
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.Strap
import io.fitplatform.domain.WaitingRecording
import io.fitplatform.shared.record.Effort
import io.fitplatform.shared.record.Finished
import io.fitplatform.shared.record.Fix
import io.fitplatform.shared.record.Gps
import io.fitplatform.shared.record.HeartStrap
import io.fitplatform.shared.record.RaceCue
import io.fitplatform.shared.record.RaceTalk
import io.fitplatform.shared.record.RecordPhase
import io.fitplatform.shared.record.RecordState
import io.fitplatform.shared.record.RecordViewModel
import io.fitplatform.shared.record.RunNote
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.record.RunVoice
import io.fitplatform.shared.record.StrapState
import io.fitplatform.shared.record.Tracker
import io.fitplatform.shared.record.Turn
import io.fitplatform.shared.record.WayState
import io.fitplatform.shared.record.WayTurn
import io.fitplatform.shared.record.effort
import io.fitplatform.shared.record.heartRateIn
import io.fitplatform.shared.record.runNote
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

private const val M = 1 / 111_194.93 // a metre in degrees of latitude

class TrackerTest {
    private fun fix(s: Int, m: Double, accuracy: Double = 5.0) = Fix(s * 1000L, 44.8 + m * M, 10.33, accuracy)

    @Test
    fun metres_add_up_and_the_pace_is_the_last_seconds() {
        val t = Tracker(Sport.RUNNING)
        (0..60).forEach { t.add(fix(it, it * 3.0), it * 1000L) }
        assertEquals(180.0, t.distanceM, 0.1)
        assertEquals(3.0, t.speedMps(60_000)!!, 0.05)
        assertNull(t.speedMps(75_000), "no signal for a while: no pace")
    }

    @Test
    fun a_phone_lying_still_goes_nowhere() {
        val t = Tracker(Sport.RUNNING)
        (0..600).forEach { t.add(fix(it, if (it % 2 == 0) 0.0 else 1.8, 6.0), it * 1000L) }
        assertEquals(0.0, t.distanceM)
    }

    @Test
    fun a_jump_does_not_count_and_a_rough_position_is_left_out() {
        val t = Tracker(Sport.RUNNING)
        (0..10).forEach { t.add(fix(it, it * 3.0), it * 1000L) }
        assertNull(t.add(fix(11, 500.0), 11_000))
        assertNull(t.add(fix(12, 36.0, accuracy = 60.0), 12_000))
        t.add(fix(13, 39.0), 13_000)
        assertEquals(39.0, t.distanceM, 0.1)
        // The place really is another one: it goes on from there, without the way between.
        (14..30).forEach { t.add(fix(it, 5000 + it * 3.0), it * 1000L) }
        assertTrue(t.distanceM < 100, "${t.distanceM}")
    }

    @Test
    fun the_way_made_during_a_pause_does_not_count() {
        val t = Tracker(Sport.RUNNING)
        (0..10).forEach { t.add(fix(it, it * 3.0), it * 1000L) }
        t.pause()
        (100..110).forEach { t.add(fix(it, 400 + (it - 100) * 3.0), it * 1000L) }
        assertEquals(60.0, t.distanceM, 0.1)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RunRecorderTest {
    private class FakeGps : Gps {
        var ms = 1_000_000L
        var onFix: ((Fix) -> Unit)? = null
        var allowed = true
        var held: RunNote? = null
        var notes = 0
        override fun now() = ms
        override fun start(onFix: (Fix) -> Unit): Boolean = allowed.also { if (it) this.onFix = onFix }
        override fun stop() { onFix = null }
        var about: Pair<Double, Double>? = null
        override fun rough(onPlace: (Pair<Double, Double>) -> Unit) { about?.let(onPlace) }
        override fun hold(note: RunNote) { held = note; notes++ }
        override fun release() { held = null }

        private var place = 0.0
        fun run(seconds: Int, mps: Double = 3.0) = repeat(seconds) {
            ms += 1000
            place += mps
            onFix?.invoke(Fix(ms, 44.8 + place * M, 10.33, 5.0))
        }
    }

    private class FakeStore : RecordingStore {
        var open: OpenRecording? = null
        val files = linkedMapOf<String, ByteArray>()
        override fun begin(id: String, sport: Sport, startAt: Instant, indoor: Boolean) { open = OpenRecording(id, sport, startAt, 0, emptyList(), indoor = indoor) }
        override fun add(id: String, point: TrackPoint, timerMs: Long) { open = open!!.let { it.copy(timerMs = timerMs, points = it.points + point) } }
        override fun guide(id: String, guide: String) { open = open!!.copy(guide = guide) }
        override fun open() = open
        override fun finish(id: String, file: ByteArray) { files[id] = file; open = null }
        override fun waiting() = files.map { WaitingRecording(it.key, it.value) }
        override fun remove(id: String) { files -= id; if (open?.id == id) open = null }
    }

    private class Server(var online: Boolean = true, private val repo: FakeActivities = FakeActivities()) : ActivityRepository by repo {
        val got = mutableListOf<ByteArray>()
        override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> =
            if (!online) Outcome.Failure(AppError.Network) else Outcome.Success(ImportSummary(1, 0, 0, 0, emptyList(), listOf("run${got.size}"))).also { got += bytes }
    }

    private object At : Clock { override fun now() = Instant.parse("2026-12-23T07:00:00Z") }

    private val said = mutableListOf<String>()
    private val buzzes = mutableListOf<Int>()
    private val voice = object : RunVoice {
        override fun say(text: String, hype: Boolean, language: String) { said += text }
        override fun buzz(times: Int) { buzzes += times }
        override fun quiet() = Unit
    }
    private val pulse = MutableStateFlow(StrapState())
    private val strap = object : HeartStrap {
        override val state = pulse
        override fun look() = Unit
        override fun stopLooking() = Unit
        override fun connect(id: String) = Unit
        override fun disconnect() = Unit
    }
    private val settings = object : RecordSettings {
        override var cue = RunCue.HYPE
        override var strap: Strap? = null
        override var live = false
        override var autoPause = false
    }
    private var shouted = listOf(LiveHeardDto(1, "Ana", LiveCheer.COFFEE))
    private val updates = mutableListOf<LiveUpdateRequest>()
    private var refused = false
    private val games = object : FriendGamesRepository {
        override suspend fun live(update: LiveUpdateRequest): Outcome<LiveAnswerDto> {
            updates += update
            return if (refused) Outcome.Failure(AppError.Server(402, "Plus")) else Outcome.Success(LiveAnswerDto(shouted.filter { it.n > update.heard }))
        }
        override suspend fun ownGhost(activityId: String) = error("unused")
        override suspend fun shout(liveId: String, cheer: LiveCheer) = error("unused")
    }
    private val gps = FakeGps()
    private val store = FakeStore()
    private val server = Server()
    private fun TestScope.recorder(words: (UiText) -> String = { "$it" }) = StandardTestDispatcher(testScheduler).let { RunRecorder(gps, store, server, YearProfiles(), At, it, it, { w -> words(w) }, voice, strap, settings, games) }

    @Test
    fun the_map_has_a_rough_place_before_the_exact_one_and_it_never_counts() = runTest {
        val r = recorder()
        gps.about = 44.8 to 10.28
        r.warmUp()
        assertEquals(44.8 to 10.28, r.state.value.near)
        assertNull(r.state.value.here)
        assertFalse(r.state.value.found)
        gps.onFix!!(Fix(gps.ms, 44.81, 10.29, 300.0))
        assertEquals(44.81 to 10.29, r.state.value.near)
        gps.onFix!!(Fix(gps.ms, 44.9, 20.5, 5_000.0))
        assertEquals(44.81 to 10.29, r.state.value.near, "too far off to show")
        r.start()
        gps.onFix!!(Fix(gps.ms + 1000, 44.81, 10.29, 300.0))
        assertEquals(0, store.open?.points?.size ?: 0)
    }

    @Test
    fun the_lock_screen_says_how_far_how_fast_the_next_turn_and_how_far_round() = runTest {
        val line = encodePolyline(listOf(44.8 to 10.33, 44.8 + 300 * M to 10.33, 44.8 + 300 * M to 10.355))
        val r = recorder { it.english() }
        r.followWay(line, listOf(RouteStreetDto(0, "Mill Street"), RouteStreetDto(300, "River Road")))
        r.start()
        gps.run(100)
        runCurrent()
        val note = gps.held!!
        assertTrue(note.title.startsWith("0.3 km, 5:") && note.title.endsWith("/km"), note.title)
        assertTrue(gps.notes < 60, "not at every step: ${gps.notes}")
        r.pause()
        runCurrent()
        assertEquals("0.3 km", gps.held!!.title)
        assertTrue(gps.held!!.paused)
    }

    @Test
    fun the_iphones_lock_screen_gets_the_numbers_one_by_one_and_a_clock_that_runs_by_itself() {
        val s = RecordState(phase = RecordPhase.RUNNING, distanceM = 3_420.0, speedMps = 3.0, timerMs = 60_000, runningSince = 1_000_000)
        val lock = runNote(s, UnitSystem.METRIC)
        assertEquals("3.4 km", lock.distance?.english())
        assertEquals("5:33 /km", lock.pace?.english())
        assertEquals(940_000, lock.fromMs, "a minute before it went on")
        assertEquals(0.42, lock.along!!, 0.001)
        assertEquals("4", lock.stone)
        val paused = runNote(s.copy(phase = RecordPhase.PAUSED, runningSince = null, speedMps = null), UnitSystem.METRIC)
        assertNull(paused.fromMs)
        assertEquals("1:00", paused.time)
        val inside = runNote(RecordState(phase = RecordPhase.RUNNING, indoor = true, runningSince = 5), UnitSystem.METRIC)
        assertTrue(inside.distance == null && inside.along == null && inside.stone == null)
        assertEquals(5, inside.fromMs)
    }

    @Test
    fun the_note_names_the_street_of_the_next_turn_and_what_is_left() {
        val way = WayState("", 1000.0, alongM = 250.0, next = WayTurn(370.0, Turn.LEFT, "River Road"))
        val s = RecordState(phase = RecordPhase.RUNNING, distanceM = 250.0, speedMps = 3.0, way = way)
        fun note(s: RecordState) = runNote(s, UnitSystem.METRIC).let { Triple(it.title.english(), it.text?.english(), it.left?.english()) }
        assertEquals(Triple("0.3 km, 5:33 /km", "Left in 120 m, River Road", "750 m left"), note(s))
        assertEquals("Right in 120 m", note(s.copy(way = way.copy(next = WayTurn(370.0, Turn.RIGHT)))).second)
        assertEquals("Straight on", note(s.copy(way = way.copy(next = null))).second)
        assertEquals("Off the route", note(s.copy(way = way.copy(off = true))).second)
        assertEquals(Triple("0.3 km, 5:33 /km", null, null), note(s.copy(way = null)))
        assertEquals(null, note(s.copy(way = way.copy(alongM = null))).third)
    }

    /** Time goes by on both clocks, and no position comes. */
    private fun TestScope.inside(seconds: Int) = repeat(seconds) {
        gps.ms += 1000
        advanceTimeBy(1000)
    }

    @Test
    fun a_treadmill_run_needs_no_place_and_says_no_distance_it_doesnt_know() = runTest {
        gps.allowed = false
        settings.live = true
        pulse.value = StrapState(connected = true, bpm = 140)
        val r = recorder { it.english() }
        r.indoors(true)
        r.start()
        inside(60)
        assertEquals(RecordPhase.RUNNING, r.state.value.phase)
        assertEquals(60_000, r.timerMs())
        assertEquals(0.0, r.state.value.distanceM)
        assertEquals("Treadmill", gps.held!!.title)
        val kept = store.open!!
        assertTrue(kept.indoor)
        assertTrue(kept.points.size in 55..60, "${kept.points.size}")
        assertTrue(kept.points.all { it.lat == null && it.hr == 140 })
        assertTrue(kept.timerMs in 58_000..60_000, "a phone that breaks it off loses no more than a moment")
        r.pause()
        inside(20)
        r.resume()
        inside(10)
        r.pause()
        assertEquals(70_000, r.timerMs())
        assertEquals("run0", r.finish(250.0))
        assertTrue(updates.isEmpty(), "friends would see a run that goes nowhere")
        assertFalse(r.state.value.indoor, "the next one is outside again")
    }

    @Test
    fun a_treadmill_run_broken_off_comes_back_as_one() = runTest {
        gps.allowed = false
        store.open = OpenRecording("a", Sport.RUNNING, Instant.parse("2026-12-23T06:50:00Z"), 300_000, listOf(TrackPoint(300_000, null, null, 0.0)), indoor = true)
        val r = recorder()
        r.catchUp()
        assertTrue(r.state.value.indoor)
        r.resume()
        inside(10)
        assertEquals(310_000, r.timerMs())
        r.discard()
    }

    @Test
    fun a_ride_or_a_route_leads_off_the_treadmill() = runTest {
        val r = recorder()
        r.indoors(true)
        assertNull(gps.onFix, "no need to look for a place")
        r.pick(Sport.WALKING)
        assertTrue(r.state.value.indoor)
        r.pick(Sport.CYCLING)
        assertFalse(r.state.value.indoor)
        assertTrue(gps.onFix != null)
        r.pick(Sport.RUNNING)
        r.indoors(true)
        r.followWay(encodePolyline(listOf(44.8 to 10.33, 44.81 to 10.33)))
        assertFalse(r.state.value.indoor)
        r.indoors(true)
        assertNull(r.state.value.way)
    }

    @Test
    fun on_a_treadmill_a_step_by_distance_waits_for_next() = runTest {
        val r = recorder()
        val step = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(400))
        r.follow(WorkoutDefinition(sport = Sport.RUNNING, name = "Repeats", steps = listOf(step, WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(5)), step)))
        r.indoors(true)
        r.start()
        assertFalse(r.state.value.guide!!.endsItself(hasHr = false, indoor = true))
        assertTrue(r.state.value.guide!!.endsItself(hasHr = false, indoor = false))
        inside(120)
        assertEquals(0, r.state.value.guide!!.step)
        r.nextStep()
        inside(7)
        assertEquals(2, r.state.value.guide!!.step, "the rest ends by the clock")
        r.discard()
    }

    @Test
    fun a_run_with_a_pause_is_measured_saved_and_sent() = runTest {
        val r = recorder()
        r.start()
        gps.run(100)
        runCurrent()
        assertEquals(297.0, r.state.value.distanceM, 1.0)
        assertEquals(100_000, r.timerMs())
        assertEquals(100, store.open!!.points.size)
        r.pause()
        gps.run(50)
        assertEquals(100_000, r.timerMs())
        assertNull(r.state.value.speedMps)
        r.resume()
        gps.run(100)
        runCurrent()
        assertEquals(200_000, r.timerMs())
        assertTrue(abs(r.state.value.distanceM - 594) < 2, "${r.state.value.distanceM}")
        assertEquals("run0", r.finish())
        assertEquals(RecordPhase.READY, r.state.value.phase)
        assertFalse(r.state.value.saving)
        assertEquals(1, server.got.size)
        assertTrue(store.files.isEmpty() && store.open == null)
        assertNull(gps.onFix)
        assertNull(gps.held)
    }

    @Test
    fun standing_still_stops_the_time_and_moving_starts_it_again() = runTest {
        settings.autoPause = true
        val r = recorder()
        r.start()
        gps.run(60)
        gps.run(9, mps = 0.0)
        assertEquals(RecordPhase.RUNNING, r.state.value.phase, "a moment is no stop")
        gps.run(30, mps = 0.0)
        runCurrent()
        assertEquals(RecordPhase.PAUSED, r.state.value.phase)
        assertTrue(r.state.value.auto)
        assertEquals(60_000, r.timerMs(), "since it stood")
        assertEquals(listOf(1), buzzes)
        gps.run(30)
        runCurrent()
        assertEquals(RecordPhase.RUNNING, r.state.value.phase)
        assertFalse(r.state.value.auto)
        assertTrue(r.timerMs() in 84_000..88_000, "${r.timerMs()}")
        assertTrue(r.state.value.distanceM in 245.0..260.0, "${r.state.value.distanceM}")
        // Told to stay paused, it does.
        gps.run(20, mps = 0.0)
        assertTrue(r.state.value.auto)
        r.pause()
        gps.run(30)
        assertEquals(RecordPhase.PAUSED, r.state.value.phase)
        r.discard()
    }

    @Test
    fun a_workout_is_never_paused_by_itself() = runTest {
        settings.autoPause = true
        val r = recorder()
        r.follow(WorkoutDefinition(sport = Sport.RUNNING, name = "Easy", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600)))))
        r.start()
        gps.run(30)
        gps.run(60, mps = 0.0)
        assertEquals(RecordPhase.RUNNING, r.state.value.phase)
        r.discard()
    }

    @Test
    fun friends_see_a_run_only_when_it_is_shown_and_a_cheer_is_said_once() = runTest {
        val r = recorder(words = { it.english() })
        r.start()
        runCurrent()
        assertTrue(updates.isEmpty(), "not shown")
        r.discard()
        settings.live = true
        r.start()
        runCurrent()
        assertEquals("Ana: Coffee is waiting!", said.last())
        assertEquals(LiveCheer.COFFEE, r.state.value.cheer?.cheer)
        gps.run(30)
        advanceTimeBy(30_001)
        assertEquals(1L, updates.last().heard)
        assertEquals(30, updates.last().seconds)
        assertNull(r.state.value.cheer)
        assertEquals(1, said.count { "Coffee" in it })
        r.finish()
        runCurrent()
        assertTrue(updates.last().done)
        val told = updates.size
        advanceTimeBy(120_000)
        assertEquals(told, updates.size, "over is over")
    }

    @Test
    fun a_run_that_may_not_be_shown_is_not_tried_again() = runTest {
        settings.live = true
        refused = true
        val r = recorder()
        r.start()
        runCurrent()
        advanceTimeBy(120_000)
        assertEquals(1, updates.size)
        r.discard()
    }

    @Test
    fun your_own_best_has_words_instead_of_a_name() {
        assertEquals("Racing your best", RaceTalk.title("").english())
        assertEquals("Your best passed you.", RaceTalk.say(RaceCue.PassedBy, "").english())
        assertEquals("You passed your best!", RaceTalk.say(RaceCue.Passed, "").english())
    }

    @Test
    fun the_page_shows_the_run_until_the_next_page_is_there() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = RecordViewModel(recorder(), YearProfiles(), FakeTraining(), settings, null)
            vm.start()
            gps.run(60)
            vm.pause()
            val far = vm.state.value.distanceM
            assertTrue(far > 100)
            vm.finish()
            fun shown(run: RecordState) = Triple(run.distanceM, run.timerMs, vm.timerMs())
            assertEquals(Triple(far, 60_000L, 60_000L), shown((vm.finished.value as Finished.Sending).run))
            runCurrent()
            val sent = vm.finished.value as Finished.Sent
            assertEquals("run0", sent.activityId)
            assertEquals(Triple(far, 60_000L, 60_000L), shown(sent.run))
            assertEquals(0.0, vm.state.value.distanceM)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun without_a_connection_it_waits_and_goes_later() = runTest {
        server.online = false
        val r = recorder()
        r.start()
        gps.run(60)
        assertNull(r.finish())
        assertEquals(1, r.state.value.waiting)
        assertEquals(1, store.files.size)
        server.online = true
        r.catchUp()
        assertEquals(0, r.state.value.waiting)
        assertEquals(1, server.got.size)
    }

    @Test
    fun a_recording_broken_off_comes_back_paused_and_can_go_on() = runTest {
        store.open = OpenRecording("a", Sport.WALKING, Instant.parse("2026-12-23T06:50:00Z"), 300_000, listOf(TrackPoint(1_000, 44.8, 10.33, 0.0), TrackPoint(300_000, 44.801, 10.33, 111.0)))
        val r = recorder()
        r.catchUp()
        assertEquals(RecordPhase.PAUSED, r.state.value.phase)
        assertEquals(111.0, r.state.value.distanceM)
        assertEquals(Sport.WALKING, r.state.value.sport)
        r.resume()
        gps.run(100, mps = 1.5)
        runCurrent()
        assertEquals(400_000, r.timerMs())
        assertTrue(r.state.value.distanceM in 250.0..262.0, "${r.state.value.distanceM}")
        assertTrue(store.open!!.points.last().elapsedMs >= 600_000, "the time it was off passed too")
    }

    @Test
    fun a_route_is_said_and_comes_back_after_a_break() = runTest {
        // 300 m north, then east: the phone runs straight on north.
        val line = encodePolyline(listOf(44.8 to 10.33, 44.8027 to 10.33, 44.8027 to 10.3338))
        val r = recorder()
        r.followWay(line, listOf(RouteStreetDto(0, "Mill Street"), RouteStreetDto(300, "River Road")), listOf("River Road"))
        r.start()
        gps.run(80)
        assertEquals("River Road", r.state.value.way?.next?.street)
        gps.run(40)
        runCurrent()
        assertTrue(store.open!!.guide!!.contains("way"))
        assertNotNull(r.state.value.way)
        assertEquals(3, said.size, "the turn, twice, then off the route: $said")
        val again = recorder()
        again.catchUp()
        assertEquals(line, again.state.value.way?.line)
        assertEquals(setOf("River Road"), again.state.value.way?.saves)
        assertNull(again.state.value.guide)
    }

    /** 1.2 km north from 110 m after the start, which Ana ran at 3 m/s; every 100 m a point. */
    private fun ana(mps: Double = 3.0): GhostDto {
        val points = (0..12).map { 44.8 + (110 + it * 100) * M to 10.33 }
        return GhostDto("run", "Ana", encode(points), points.indices.map { (it * 100 / mps).toInt() })
    }

    private fun encode(points: List<Pair<Double, Double>>): String = buildString {
        var a = 0
        var b = 0
        fun put(v: Int) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) { append(((x and 0x1f or 0x20) + 63).toChar()); x = x shr 5 }
            append((x + 63).toChar())
        }
        for ((lat, lng) in points) {
            val y = (lat * 1e5).roundToInt()
            val x = (lng * 1e5).roundToInt()
            put(y - a); put(x - b)
            a = y; b = x
        }
    }

    @Test
    fun a_friend_is_raced_from_where_the_route_begins_and_pauses_count_for_no_one() = runTest {
        settings.cue = RunCue.OFF
        val r = recorder { it.english() }
        r.race(ana())
        assertEquals("Ana", r.state.value.race?.name)
        r.start()
        gps.run(20)
        assertNull(r.state.value.race?.aheadS, "80 m on the way there")
        gps.run(20)
        runCurrent()
        assertTrue(abs(r.state.value.race!!.aheadS!!) < 1.5, "${r.state.value.race}")
        // Faster, then a pause, then slower than she was.
        gps.run(60, mps = 4.0)
        r.pause()
        gps.run(100, mps = 0.0)
        r.resume()
        val lead = r.state.value.race!!.aheadS!!
        assertEquals(20.0, lead, 3.0)
        gps.run(120, mps = 2.0)
        runCurrent()
        assertTrue(r.state.value.race!!.aheadS!! < -10, "${r.state.value.race}")
        assertNotNull(r.state.value.race!!.at)

        // Broken off and gone on with, she is as far ahead as before.
        val again = recorder { it.english() }
        again.catchUp()
        assertEquals("Racing Ana", RaceTalk.line(again.state.value.race!!).english())
        again.resume()
        gps.run(2, mps = 2.0)
        assertEquals(r.state.value.race!!.aheadS!!, again.state.value.race!!.aheadS!!, 4.0)
        gps.run(400)
        runCurrent()
        assertTrue(again.state.value.race!!.done)
        assertEquals("Racing Ana. Go!", said.first())
        assertTrue("Ana passed you." in said && said.any { it.endsWith("behind Ana.") } && said.last().startsWith("Ana won by"), "$said")
        assertTrue(said.none { "route" in it }, "$said")
    }

    @Test
    fun a_race_is_dropped_with_its_route() = runTest {
        val r = recorder()
        r.race(ana())
        r.followWay(null)
        assertNull(r.state.value.race)
        r.race(ana().copy(seconds = listOf(0, 1)))
        assertNull(r.state.value.race, "times that don't fit the way")
    }

    @Test
    fun not_allowed_nothing_starts_and_discarded_nothing_stays() = runTest {
        gps.allowed = false
        val r = recorder()
        r.start()
        assertEquals(RecordPhase.READY, r.state.value.phase)
        gps.allowed = true
        r.start()
        gps.run(20)
        r.pause()
        r.discard()
        runCurrent()
        assertNull(store.open)
        assertEquals(RecordPhase.READY, r.state.value.phase)
        assertTrue(server.got.isEmpty())
    }

    @Test
    fun signed_out_it_stays_on_the_phone() = runTest {
        val r = recorder()
        r.start()
        gps.run(20)
        r.leave()
        runCurrent()
        assertNotNull(store.open)
        assertNull(gps.held)
        assertEquals(RecordPhase.READY, r.state.value.phase)
    }

    @Test
    fun every_kilometre_buzzes_and_speaks_once_with_its_time() = runTest {
        val r = recorder()
        r.start()
        gps.run(700)
        runCurrent()
        assertEquals(listOf(2, 2), buzzes)
        assertEquals(2, said.size)
        assertTrue("OneOf" !in said[0] && "OneOf" in said[1], "the first is only the shout")
        settings.cue = RunCue.OFF
        gps.run(400)
        runCurrent()
        assertEquals(2, said.size)
    }

    @Test
    fun a_workout_is_followed_step_by_step_and_its_steps_are_the_laps() = runTest {
        pulse.value = StrapState(connected = true, bpm = 150)
        val r = recorder()
        r.follow(
            WorkoutDefinition(
                sport = Sport.RUNNING, name = "Intervals",
                steps = listOf(
                    WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(60)),
                    WorkoutStep.Repeat(2, listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(300)), WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.LapButton))),
                ),
            ),
        )
        r.start()
        gps.run(59)
        assertEquals(0, r.state.value.guide?.step)
        gps.run(1)
        assertEquals(1, r.state.value.guide?.step)
        gps.run(101)
        assertEquals(2, r.state.value.guide?.step)
        gps.run(200)
        assertEquals(2, r.state.value.guide?.step, "until Next is tapped")
        r.nextStep()
        assertEquals(3, r.state.value.guide?.step)
        runCurrent()
        // Broken off here, it goes on in the same step.
        assertTrue(store.open!!.guide!!.contains("\"step\":3"))
        val laps = r.state.value.guide!!.lapsUntil(r.timerMs(), 400_000, r.state.value.distanceM)
        assertEquals(listOf<Int?>(0, 1, 2), laps.map { it.step })
        assertEquals(60_000, laps[0].timerMs)
        assertEquals(300.0, laps[1].distanceM, 6.0)
        assertEquals(150, store.open!!.points.last().hr)
        assertEquals(4, buzzes.count { it == 3 })
        r.finish()
    }

    @Test
    fun effort_says_which_way_to_go() {
        val pace = StepTarget.Pace(260, 5)
        assertEquals(Effort.GOOD, effort(pace, 1000 / 262.0, null, emptyList()))
        assertEquals(Effort.FASTER, effort(pace, 1000 / 290.0, null, emptyList()))
        assertEquals(Effort.SLOWER, effort(pace, 1000 / 240.0, null, emptyList()))
        assertNull(effort(pace, null, null, emptyList()))
        assertEquals(Effort.SLOWER, effort(StepTarget.HeartRateZone(2), 3.0, 160, listOf(HeartRateZoneDto(2, 120, 140))))
        assertNull(effort(StepTarget.HeartRateZone(2), 3.0, null, listOf(HeartRateZoneDto(2, 120, 140))))
    }

    @Test
    fun a_straps_message_is_read_as_bluetooth_lays_it_down() {
        assertEquals(142, heartRateIn(byteArrayOf(0x00, 142.toByte())))
        assertEquals(142, heartRateIn(byteArrayOf(0x16, 142.toByte(), 0x10, 0x03)))
        assertEquals(200, heartRateIn(byteArrayOf(0x01, 200.toByte(), 0)))
        assertNull(heartRateIn(byteArrayOf(0x04, 142.toByte())), "off the skin")
        assertNull(heartRateIn(byteArrayOf(0x00, 0)))
        assertNull(heartRateIn(byteArrayOf()))
    }
}
