package io.fitplatform.shared.record

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.fit.FitWriter
import io.fitplatform.contracts.fit.Track
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.load
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt

/** The phone's GPS. Everything is called, and calls back, on the main thread. */
interface Gps {
    /** Milliseconds on a clock that goes on while the phone sleeps, and that nobody can set. */
    fun now(): Long

    /** Started again while running, it goes on. False when the phone doesn't allow it. */
    fun start(onFix: (Fix) -> Unit): Boolean
    fun stop()

    /** Keeps the app going with the screen off, and says so where the phone wants that: Android's notification. */
    fun hold(distance: String, paused: Boolean) = Unit
    fun release() = Unit
}

enum class RecordPhase { READY, RUNNING, PAUSED }

data class RecordState(
    val phase: RecordPhase = RecordPhase.READY,
    val sport: Sport = Sport.RUNNING,
    val distanceM: Double = 0.0,
    /** Moving on while [runningSince] is set: see [RunRecorder.timerMs]. */
    val timerMs: Long = 0,
    val runningSince: Long? = null,
    val speedMps: Double? = null,
    /** The way so far, for the map; a little behind the numbers. */
    val route: List<Pair<Double, Double>> = emptyList(),
    val here: Pair<Double, Double>? = null,
    /** The phone knows where it is, well enough to count. */
    val found: Boolean = false,
    /** Finished ones the server doesn't have yet. */
    val waiting: Int = 0,
    val saving: Boolean = false,
) {
    val active: Boolean get() = phase != RecordPhase.READY
}

/**
 * Records a run with the phone's GPS. There is one, for as long as the app lives: the page may close, the screen go
 * dark. Each point is saved as it comes, so a recording the phone broke off waits, paused, when the app opens again.
 */
@OptIn(ExperimentalUuidApi::class)
class RunRecorder(
    private val gps: Gps,
    private val store: RecordingStore,
    private val activities: ActivityRepository,
    private val profiles: ProfileRepository,
    private val clock: Clock = ServerClock,
    private val main: CoroutineDispatcher = Dispatchers.Main,
    /** One at a time, in order. */
    private val disk: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    private val words: suspend (UiText) -> String = { it.load() },
) {
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val _state = MutableStateFlow(RecordState())
    val state: StateFlow<RecordState> = _state.asStateFlow()

    private class Run(val id: String, val sport: Sport, val startAt: Instant, val tracker: Tracker, /** When it started, on the GPS's clock. */ var origin: Long)

    private var run: Run? = null
    private var units = UnitSystem.METRIC
    private var pausedAt = 0L
    private var drawnAt = 0L
    private var said: Pair<String, Boolean>? = null
    private val sending = Mutex()

    fun timerMs(s: RecordState = _state.value): Long = s.timerMs + (s.runningSince?.let { (gps.now() - it).coerceAtLeast(0) } ?: 0)

    /** The page is open: look for the phone's place before the start, so the first metres count. */
    fun warmUp() {
        if (_state.value.phase == RecordPhase.READY) gps.start(::onFix)
    }

    /** The page closed again. A run goes on. */
    fun coolDown() {
        if (_state.value.phase == RecordPhase.READY) {
            gps.stop()
            _state.update { it.copy(found = false, here = null) }
        }
    }

    fun pick(sport: Sport) = _state.update { if (it.active) it else it.copy(sport = sport) }

    fun start() {
        val s = _state.value
        if (s.active || s.saving || !gps.start(::onFix)) return
        val now = gps.now()
        val r = Run(Uuid.random().toString(), s.sport, clock.now(), Tracker(s.sport), now)
        run = r
        drawnAt = 0
        _state.update { it.copy(phase = RecordPhase.RUNNING, distanceM = 0.0, timerMs = 0, runningSince = now, speedMps = null, route = emptyList()) }
        scope.launch(disk) { store.begin(r.id, r.sport, r.startAt) }
        scope.launch {
            units = profiles.observe().firstOrNull()?.unitSystem ?: units
            say()
        }
    }

    fun pause() {
        if (_state.value.phase != RecordPhase.RUNNING) return
        run?.tracker?.pause()
        pausedAt = gps.now()
        _state.update { it.copy(phase = RecordPhase.PAUSED, timerMs = timerMs(it), runningSince = null, speedMps = null) }
        draw()
        say()
    }

    fun resume() {
        if (_state.value.phase != RecordPhase.PAUSED || !gps.start(::onFix)) return
        _state.update { it.copy(phase = RecordPhase.RUNNING, runningSince = gps.now()) }
        say()
    }

    /** Ends it and sends it. What it became at the server, or null while it waits on the phone for a connection. */
    suspend fun finish(): String? = scope.async { end() }.await() // goes on when the page that asked is closed

    private suspend fun end(): String? {
        val r = run ?: return null
        if (_state.value.saving) return null
        pause()
        val s = _state.value
        val points = r.tracker.points.toList()
        // The end is the last pause, not when Finish was tapped; never before the last point or the time run.
        val elapsed = maxOf(pausedAt - r.origin, points.lastOrNull()?.elapsedMs ?: 0, s.timerMs)
        _state.update { it.copy(saving = true) }
        val track = Track(r.sport, r.startAt, TimeZone.currentSystemDefault().offsetAt(r.startAt).totalSeconds, elapsed, s.timerMs, points)
        withContext(disk) { store.finish(r.id, FitWriter.write(track)) }
        clear()
        _state.update { it.copy(saving = true) }
        return try {
            send()[r.id]
        } finally {
            _state.update { it.copy(saving = false) }
        }
    }

    fun discard() {
        val id = run?.id ?: return
        clear()
        scope.launch(disk) { store.remove(id) }
    }

    /** A recording that was broken off comes back, paused; finished ones that couldn't be sent go now. */
    suspend fun catchUp() = withContext(main) {
        if (run == null) {
            val open = withContext(disk) { store.open() }
            if (open != null && run == null) {
                // The time since it broke off passed too, whatever the phone did.
                val elapsed = maxOf((clock.now() - open.startAt).inWholeMilliseconds, open.points.lastOrNull()?.elapsedMs ?: 0)
                run = Run(open.id, open.sport, open.startAt, Tracker(open.sport, open.points), gps.now() - elapsed)
                pausedAt = gps.now() - elapsed + maxOf(open.points.lastOrNull()?.elapsedMs ?: 0, open.timerMs)
                _state.update { it.copy(phase = RecordPhase.PAUSED, sport = open.sport, distanceM = run!!.tracker.distanceM, timerMs = open.timerMs, runningSince = null) }
                draw()
            }
        }
        send()
    }

    /** Someone signs out: what is recorded stays theirs, for when they are back. */
    fun leave() {
        scope.launch {
            pause()
            clear()
            _state.value = RecordState()
        }
    }

    private suspend fun send(): Map<String, String> = sending.withLock {
        val sent = HashMap<String, String>()
        val waiting = withContext(disk) { store.waiting() }
        for (w in waiting) {
            val result = activities.import("${w.id}.fit", w.file)
            val id = (result as? Outcome.Success)?.value?.ids?.firstOrNull() ?: continue
            withContext(disk) { store.remove(w.id) }
            sent[w.id] = id
        }
        _state.update { it.copy(waiting = waiting.size - sent.size) }
        sent
    }

    private fun clear() {
        run = null
        said = null
        gps.stop()
        gps.release()
        _state.update { RecordState(sport = it.sport, waiting = it.waiting) }
    }

    private fun onFix(fix: Fix) {
        val good = fix.accuracyM <= Tracker.MAX_ACCURACY_M
        val r = run
        val phase = _state.value.phase
        if (r != null && phase == RecordPhase.RUNNING) {
            val elapsed = fix.atMs - r.origin
            // Older than the start or the last Resume: the phone's memory, not where it is.
            val point = if (fix.atMs >= (_state.value.runningSince ?: 0)) r.tracker.add(fix, elapsed) else null
            if (point != null) {
                val timer = timerMs()
                scope.launch(disk) { store.add(r.id, point, timer) }
            }
            _state.update { it.copy(distanceM = r.tracker.distanceM, speedMps = r.tracker.speedMps(elapsed), found = good, here = if (good) fix.lat to fix.lng else it.here) }
            if (gps.now() - drawnAt >= DRAW_EVERY_MS) draw()
            say()
        } else {
            _state.update { it.copy(found = good, here = if (good) fix.lat to fix.lng else it.here) }
            // Forgotten on pause, it shouldn't empty the battery. Resume finds the place again.
            if (phase == RecordPhase.PAUSED && gps.now() - pausedAt > FORGOTTEN_MS) gps.stop()
        }
    }

    private fun draw() {
        drawnAt = gps.now()
        val route = run?.tracker?.points.orEmpty().map(TrackPoint::place)
        _state.update { it.copy(route = route, here = it.here ?: route.lastOrNull()) }
    }

    /** Only when the words change: a tenth of a kilometre, or a pause. */
    private fun say() {
        val s = _state.value
        scope.launch {
            val now = words(ActivityFormat.distanceShort(s.distanceM, units)) to (s.phase == RecordPhase.PAUSED)
            if (run == null || now == said) return@launch
            said = now
            gps.hold(now.first, now.second)
        }
    }

    private companion object {
        const val DRAW_EVERY_MS = 3_000L
        const val FORGOTTEN_MS = 600_000L
    }
}

private fun TrackPoint.place() = lat to lng
