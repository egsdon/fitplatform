package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.OpenRecording
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.WaitingRecording
import io.fitplatform.shared.record.Fix
import io.fitplatform.shared.record.Gps
import io.fitplatform.shared.record.RecordPhase
import io.fitplatform.shared.record.RunRecorder
import io.fitplatform.shared.record.Tracker
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val M = 1 / 111_194.93 // a metre in degrees of latitude

class TrackerTest {
    private fun fix(s: Int, m: Double, accuracy: Double = 5.0) = Fix(s * 1000L, 44.8 + m * M, 20.45, accuracy)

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
        var held: Pair<String, Boolean>? = null
        override fun now() = ms
        override fun start(onFix: (Fix) -> Unit): Boolean = allowed.also { if (it) this.onFix = onFix }
        override fun stop() { onFix = null }
        override fun hold(distance: String, paused: Boolean) { held = distance to paused }
        override fun release() { held = null }

        private var place = 0.0
        fun run(seconds: Int, mps: Double = 3.0) = repeat(seconds) {
            ms += 1000
            place += mps
            onFix?.invoke(Fix(ms, 44.8 + place * M, 20.45, 5.0))
        }
    }

    private class FakeStore : RecordingStore {
        var open: OpenRecording? = null
        val files = linkedMapOf<String, ByteArray>()
        override fun begin(id: String, sport: Sport, startAt: Instant) { open = OpenRecording(id, sport, startAt, 0, emptyList()) }
        override fun add(id: String, point: TrackPoint, timerMs: Long) { open = open!!.let { it.copy(timerMs = timerMs, points = it.points + point) } }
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

    private val gps = FakeGps()
    private val store = FakeStore()
    private val server = Server()
    private fun TestScope.recorder() = StandardTestDispatcher(testScheduler).let { RunRecorder(gps, store, server, YearProfiles(), At, it, it) { w -> "$w" } }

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
        store.open = OpenRecording("a", Sport.WALKING, Instant.parse("2026-12-23T06:50:00Z"), 300_000, listOf(TrackPoint(1_000, 44.8, 20.45, 0.0), TrackPoint(300_000, 44.801, 20.45, 111.0)))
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
}
