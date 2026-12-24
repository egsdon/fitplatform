package io.fitplatform.shared.record

import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.LiveHeardDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.contracts.api.streets.RouteStreetDto
import io.fitplatform.contracts.fit.FitWriter
import io.fitplatform.contracts.fit.Track
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.SafetyRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.UiText
import io.fitplatform.shared.load
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_paused
import io.fitplatform.shared.resources.voice_language
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** The phone's GPS. Everything is called, and calls back, on the main thread. */
interface Gps {
    /** Milliseconds on a clock that goes on while the phone sleeps, and that nobody can set. */
    fun now(): Long

    /** Started again while running, it goes on. False when the phone doesn't allow it. */
    fun start(onFix: (Fix) -> Unit): Boolean
    fun stop()

    /** Roughly where the phone is, at once: what it remembers, or Wi-Fi and masts. Good for a map, never counted. Not called back where it isn't known or allowed. */
    fun rough(onPlace: (Pair<Double, Double>) -> Unit) = Unit

    /** Keeps the app going with the screen off, and shows the run there where the phone can: Android's notification. */
    fun hold(note: RunNote) = Unit
    fun release() = Unit
}

enum class RecordPhase { READY, RUNNING, PAUSED }

data class RecordState(
    val phase: RecordPhase = RecordPhase.READY,
    /** Paused by itself, as the phone stands still: it goes on by itself too. */
    val auto: Boolean = false,
    val sport: Sport = Sport.RUNNING,
    /** On a treadmill: the time and the pulse. How far it was, the treadmill says at the end. */
    val indoor: Boolean = false,
    val distanceM: Double = 0.0,
    /** Moving on while [runningSince] is set: see [RunRecorder.timerMs]. */
    val timerMs: Long = 0,
    val runningSince: Long? = null,
    val speedMps: Double? = null,
    /** The way so far, for the map; a little behind the numbers. */
    val route: List<Pair<Double, Double>> = emptyList(),
    val here: Pair<Double, Double>? = null,
    /** Roughly where, until [here] is known: for the map alone. */
    val near: Pair<Double, Double>? = null,
    /** The phone knows where it is, well enough to count. */
    val found: Boolean = false,
    /** Finished ones the server doesn't have yet. */
    val waiting: Int = 0,
    val saving: Boolean = false,
    /** The workout it follows; before the start, the one picked. */
    val guide: Guide? = null,
    /** The route it follows, and how it stands with it. */
    val way: WayState? = null,
    /** The friend's run it races, along [way]. */
    val race: RaceState? = null,
    /** What a friend just shouted. */
    val cheer: LiveHeardDto? = null,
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
    private val voice: RunVoice? = null,
    private val strap: HeartStrap? = null,
    private val settings: RecordSettings? = null,
    private val games: FriendGamesRepository? = null,
    private val safety: SafetyRepository? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val _state = MutableStateFlow(RecordState())
    val state: StateFlow<RecordState> = _state.asStateFlow()

    private class Run(val id: String, val sport: Sport, val startAt: Instant, val tracker: Tracker, /** When it started, on the GPS's clock. */ var origin: Long, val indoor: Boolean = false) {
        /** The kilometres or miles said so far, and when the last one was, on the run's clock; unknown after a break. */
        var marks = 0
        var markedAt: Long? = 0
    }

    private var run: Run? = null
    private var follower: WayFollower? = null
    private var racer: Racer? = null
    private var live: LiveShow? = null
    private var watched: SafetyShow? = null
    private var units = UnitSystem.METRIC
    private var pausedAt = 0L

    /** When the phone last moved, or the time was started, on the GPS's clock. */
    private var movedAt = 0L

    /** Where it paused by itself. */
    private var stoodAt: Fix? = null
    private var drawnAt = 0L
    private var said: RunNote? = null
    private var saidAt = 0L
    private val sending = Mutex()
    private var ticking: Job? = null

    fun timerMs(s: RecordState = _state.value): Long = s.timerMs + (s.runningSince?.let { (gps.now() - it).coerceAtLeast(0) } ?: 0)

    /** The page is open: look for the phone's place, and the strap, before the start, so the first metres count. */
    fun warmUp() {
        settings?.strap?.let { strap?.connect(it.id) }
        if (_state.value.phase == RecordPhase.READY && !_state.value.indoor && gps.start(::onFix)) gps.rough { at -> _state.update { it.copy(near = at) } }
    }

    /** The page closed again. A run goes on. */
    fun coolDown() {
        if (_state.value.phase == RecordPhase.READY) {
            gps.stop()
            strap?.disconnect()
            _state.update { it.copy(found = false, here = null, near = it.here ?: it.near) }
        }
    }

    fun pick(sport: Sport) {
        _state.update { if (it.active) it else it.copy(sport = sport, guide = it.guide?.takeIf { g -> g.definition.sport == sport }) }
        if (sport == Sport.CYCLING) indoors(false)
    }

    /** On a treadmill, where no place is needed; or out again. */
    fun indoors(on: Boolean) {
        val s = _state.value
        if (s.active || s.indoor == on) return
        if (on) {
            followWay(null)
            gps.stop()
            settings?.strap?.let { strap?.connect(it.id) }
        }
        _state.update { it.copy(indoor = on, found = false, here = null, near = it.here ?: it.near) }
        if (!on) warmUp()
    }

    /** Follow this workout; null for none. */
    fun follow(workout: WorkoutDefinition?) {
        _state.update { if (it.active) it else it.copy(guide = workout?.let(::Guide), sport = workout?.sport ?: it.sport) }
        if (workout?.sport == Sport.CYCLING) indoors(false)
    }

    /** Follow this route, an encoded polyline; null for none. [streets] are along it, and [saves] those of yours it keeps. */
    fun followWay(line: String?, streets: List<RouteStreetDto> = emptyList(), saves: List<String> = emptyList()) {
        if (_state.value.active) return
        if (line != null) indoors(false)
        follower = line?.let { WayFollower.of(it, streets, saves.toSet()) }
        racer = null
        _state.update { it.copy(way = follower?.state, race = null) }
    }

    /** Race this run, a friend's or your own, along its way. */
    fun race(ghost: GhostDto) {
        if (_state.value.active) return
        followWay(ghost.line)
        racer = follower?.takeIf { it.fits(ghost.seconds) }?.let { Racer(ghost, it) }
        _state.update { it.copy(race = racer?.state, sport = Sport.RUNNING, guide = null) }
    }

    /** On to the workout's next step. */
    fun nextStep() {
        val g = _state.value.guide ?: return
        val r = run ?: return
        if (_state.value.phase == RecordPhase.RUNNING) moveTo(r, g.next(timerMs(), gps.now() - r.origin, r.tracker.distanceM))
    }

    /** How the choice for each kilometre sounds. */
    fun tryOut(cue: RunCue) {
        scope.launch {
            loadUnits()
            cue(cue, 2) { CueWords.mark(1, null, units, cue) }
        }
    }

    fun start() {
        val s = _state.value
        if (s.active || s.saving || !s.indoor && !gps.start(::onFix)) return
        val now = gps.now()
        val r = Run(Uuid.random().toString(), s.sport, clock.now(), Tracker(s.sport), now, s.indoor)
        run = r
        drawnAt = 0
        movedAt = now
        _state.update { it.copy(phase = RecordPhase.RUNNING, distanceM = 0.0, timerMs = 0, runningSince = now, speedMps = null, route = emptyList()) }
        scope.launch(disk) { store.begin(r.id, r.sport, r.startAt, r.indoor) }
        scope.launch {
            loadUnits()
            say()
            _state.value.guide?.let { sayStep(it) }
        }
        keep(r)
        tick()
        show(r, goingOn = false)
    }

    /** Also makes a pause it took by itself one that waits for Resume. */
    fun pause() {
        if (_state.value.phase == RecordPhase.PAUSED) _state.update { it.copy(auto = false) } else pause(gps.now(), auto = false)
    }

    private fun pause(at: Long, auto: Boolean) {
        val s = _state.value
        if (s.phase != RecordPhase.RUNNING) return
        run?.tracker?.pause()
        pausedAt = at
        val timer = s.timerMs + (at - (s.runningSince ?: at)).coerceAtLeast(0)
        _state.update { it.copy(phase = RecordPhase.PAUSED, auto = auto, timerMs = timer, runningSince = null, speedMps = null) }
        draw()
        say()
    }

    fun resume() {
        if (_state.value.phase != RecordPhase.PAUSED || !_state.value.indoor && !gps.start(::onFix)) return
        movedAt = gps.now()
        _state.update { it.copy(phase = RecordPhase.RUNNING, auto = false, runningSince = movedAt) }
        settings?.strap?.let { strap?.connect(it.id) }
        say()
        tick()
        run?.let { if (live == null && watched == null) show(it, goingOn = true) }
    }

    /**
     * Ends it and sends it. What it became at the server, or null while it waits on the phone for a connection.
     * [treadmillM]: what the treadmill said, where the phone couldn't measure.
     */
    suspend fun finish(treadmillM: Double = 0.0): String? = scope.async { end(treadmillM) }.await() // goes on when the page that asked is closed

    private suspend fun end(treadmillM: Double): String? {
        val r = run ?: return null
        if (_state.value.saving) return null
        pause()
        val s = _state.value
        val points = r.tracker.points.toList()
        // The end is the last pause, not when Finish was tapped; never before the last point or the time run.
        val elapsed = maxOf(pausedAt - r.origin, points.lastOrNull()?.elapsedMs ?: 0, s.timerMs)
        _state.update { it.copy(saving = true) }
        val track = Track(
            r.sport, r.startAt, TimeZone.currentSystemDefault().offsetAt(r.startAt).totalSeconds, elapsed, s.timerMs, points,
            s.guide?.lapsUntil(s.timerMs, elapsed, r.tracker.distanceM).orEmpty(), r.indoor, if (r.indoor) treadmillM else r.tracker.distanceM,
        )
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
                run = Run(open.id, open.sport, open.startAt, Tracker(open.sport, open.points), gps.now() - elapsed, open.indoor)
                val followed = open.guide?.let(::followedOf)
                follower = followed?.way?.let { WayFollower.of(it, followed.streets, followed.saves, followed.back) }
                racer = followed?.ghost?.let { g -> follower?.takeIf { it.fits(g.seconds) }?.let { Racer(g, it) } }
                followed?.raceFromMs?.let { racer?.goOn(it, followed.raceFromS) }
                pausedAt = gps.now() - elapsed + maxOf(open.points.lastOrNull()?.elapsedMs ?: 0, open.timerMs)
                _state.update { it.copy(phase = RecordPhase.PAUSED, sport = open.sport, indoor = open.indoor, distanceM = run!!.tracker.distanceM, timerMs = open.timerMs, runningSince = null, guide = followed?.guide, way = follower?.state, race = racer?.state) }
                loadUnits()
                run?.let { it.marks = marks(it); it.markedAt = null }
                draw()
            }
        }
        if (safety != null && settings != null && watched == null) SafetyShow.settle(safety, settings)
        send()
    }

    /** Someone signs out: what is recorded stays theirs, for when they are back. */
    fun leave() {
        settings?.safety = null
        settings?.safetyOwed = null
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

    /** Friends see it, if they may. A treadmill goes nowhere they could follow. */
    private fun show(r: Run, goingOn: Boolean) {
        if (r.indoor) return
        if (safety != null && settings?.safety != null) watched = SafetyShow(safety, settings, scope) {
            val at = r.tracker.points.lastOrNull()
            SafetyRunRequest(r.startAt, r.tracker.distanceM, (timerMs() / 1000).toInt(), at?.lat, at?.lng)
        }
        val games = games ?: return
        if (settings?.live != true) return
        live = LiveShow(games, scope, r.startAt, goingOn, now = { r.tracker.distanceM to (timerMs() / 1000).toInt() }) { shouted ->
            _state.update { it.copy(cheer = shouted) }
            scope.launch {
                delay(SHOUT_SHOWS_MS)
                _state.update { if (it.cheer == shouted) it.copy(cheer = null) else it }
            }
            settings.cue.let { c -> cue(c, 2) { LiveTalk.line(shouted) } }
        }
    }

    private fun clear() {
        live?.end()
        live = null
        watched?.end(clock.now())
        watched = null
        run = null
        follower = null
        racer = null
        said = null
        ticking?.cancel()
        gps.stop()
        gps.release()
        strap?.disconnect()
        voice?.quiet()
        _state.update { RecordState(sport = it.sport, waiting = it.waiting, near = it.here ?: it.near) }
    }

    private fun onFix(fix: Fix) {
        val good = fix.accuracyM <= Tracker.MAX_ACCURACY_M
        val r = run
        val phase = _state.value.phase
        if (r != null && phase == RecordPhase.RUNNING) {
            val elapsed = fix.atMs - r.origin
            // Older than the start or the last Resume: the phone's memory, not where it is.
            val point = if (fix.atMs >= (_state.value.runningSince ?: 0)) r.tracker.add(fix, elapsed, strap?.state?.value?.bpm) else null
            if (point != null) {
                movedAt = fix.atMs
                val timer = timerMs()
                scope.launch(disk) { store.add(r.id, point, timer) }
            }
            _state.update { it.copy(distanceM = r.tracker.distanceM, speedMps = r.tracker.speedMps(elapsed), found = good, here = if (good) fix.lat to fix.lng else it.here) }
            if (gps.now() - drawnAt >= DRAW_EVERY_MS) draw()
            say()
            mark(r)
            guide(r)
            if (good) way(fix, r.tracker.speedMps(elapsed))
            race(r)
            if (good && point == null) stand(fix)
        } else {
            _state.update { it.copy(found = good, here = if (good) fix.lat to fix.lng else it.here, near = if (good || fix.accuracyM > ROUGH_M) it.near else fix.lat to fix.lng) }
            val stood = stoodAt
            if (good && stood != null && _state.value.auto && Tracker.meters(stood.lat, stood.lng, fix.lat, fix.lng) >= maxOf(MOVES_ON_M, fix.accuracyM)) {
                buzz()
                resume()
                return
            }
            // Forgotten on pause, it shouldn't empty the battery. Resume finds the place again.
            if (phase == RecordPhase.PAUSED && gps.now() - pausedAt > if (_state.value.auto) STANDS_MS else FORGOTTEN_MS) {
                _state.update { it.copy(auto = false) }
                gps.stop()
            }
        }
    }

    /** Standing still for a while: the time stops where the standing began. Never in a workout or a race, whose time goes on. */
    private fun stand(fix: Fix) {
        val s = _state.value
        if (settings?.autoPause != true || s.phase != RecordPhase.RUNNING || s.guide?.done == false || s.race?.done == false) return
        if (fix.atMs - movedAt < STILL_MS) return
        stoodAt = fix
        pause(movedAt, auto = true)
        buzz()
    }

    private fun buzz() {
        if (settings?.cue != RunCue.OFF) voice?.buzz(1)
    }

    private suspend fun loadUnits() {
        units = profiles.observe().firstOrNull()?.unitSystem ?: units
    }

    private fun marks(r: Run): Int = (r.tracker.distanceM / (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM)).toInt()

    /** Another kilometre or mile is done; riding, every fifth. */
    private fun mark(r: Run) {
        val n = marks(r)
        if (n <= r.marks) return
        val now = timerMs()
        val split = r.markedAt?.takeIf { n == r.marks + 1 }?.let { ((now - it) / 1000.0).roundToInt() }
        r.marks = n
        r.markedAt = now
        val cue = settings?.cue ?: return
        if (r.sport != Sport.CYCLING) cue(cue, 2) { CueWords.mark(n, split, units, cue) } else if (n % 5 == 0) cue(cue, 2) { CueWords.mark(n, null, units, cue) }
    }

    private fun say(voice: RunVoice, text: UiText, hype: Boolean) {
        scope.launch { voice.say(words(text), hype, words(uiText(Res.string.voice_language))) }
    }

    private fun cue(cue: RunCue, buzzes: Int, text: () -> UiText) {
        val voice = voice ?: return
        if (cue == RunCue.OFF) return
        voice.buzz(buzzes)
        if (cue != RunCue.BUZZ) say(voice, text(), hype = cue == RunCue.HYPE)
    }

    /** A route was picked to be led along it: turns are said whatever a kilometre says, and never shouted. */
    private fun way(fix: Fix, speedMps: Double?) {
        val f = follower ?: return
        val back = f.back
        val cues = f.move(fix.lat, fix.lng, speedMps)
        if (f.back != back) run?.let(::keep)
        _state.update { it.copy(way = f.state) }
        val voice = voice ?: return
        // How the race ended says it already.
        for (cue in if (racer == null) cues else cues - WayCue.Done) {
            voice.buzz(if (cue is WayCue.Now && cue.turn == Turn.LEFT) 1 else 2)
            say(voice, WayWords.say(cue, units), hype = false)
        }
    }

    private fun race(r: Run) {
        val racer = racer ?: return
        val cues = racer.move(timerMs())
        _state.update { it.copy(race = racer.state) }
        if (RaceCue.Go in cues) keep(r)
        val voice = voice ?: return
        for (cue in cues) {
            voice.buzz(2)
            // Only what is worth shouting about.
            val loud = settings?.cue == RunCue.HYPE && (cue == RaceCue.Go || cue == RaceCue.Passed || cue is RaceCue.Won)
            say(voice, RaceTalk.say(cue, racer.ghost.name), hype = loud)
        }
    }

    private fun guide(r: Run) {
        val s = _state.value
        val g = s.guide ?: return
        if (s.phase != RecordPhase.RUNNING || g.done) return
        val moved = g.at(timerMs(s), gps.now() - r.origin, r.tracker.distanceM, strap?.state?.value?.bpm)
        if (moved.step != g.step) moveTo(r, moved)
    }

    private fun moveTo(r: Run, g: Guide) {
        _state.update { it.copy(guide = g) }
        keep(r)
        sayStep(g)
    }

    private fun sayStep(g: Guide) {
        val cue = settings?.cue ?: return
        val step = g.now
        cue(cue, 3) { if (step != null) CueWords.step(step, g.definition.sport, units) else CueWords.done(cue) }
    }

    /** What it follows, for a recording that is broken off. */
    private fun keep(r: Run) {
        val followed = Followed(_state.value.guide, follower?.state?.line, racer?.ghost, racer?.state?.fromMs, racer?.state?.fromS ?: 0.0, follower?.streets.orEmpty(), follower?.state?.saves.orEmpty(), follower?.back == true)
        if (followed.guide != null || followed.way != null) scope.launch(disk) { store.guide(r.id, ContractsJson.encodeToString(Followed.serializer(), followed)) }
    }

    private fun followedOf(json: String): Followed? = try {
        ContractsJson.decodeFromString(Followed.serializer(), json)
    } catch (_: SerializationException) {
        null
    }

    /** Steps by time end on time, also under a bridge, where no position comes. On a treadmill it is all there is. */
    private fun tick() {
        ticking?.cancel()
        if (_state.value.guide == null && !_state.value.indoor) return
        ticking = scope.launch {
            while (_state.value.let { it.phase == RecordPhase.RUNNING && (it.indoor || it.guide?.done == false) }) {
                delay(TICK_MS)
                run?.let {
                    guide(it)
                    if (it.indoor) beat(it)
                }
            }
        }
    }

    /** Each second on a treadmill: the pulse, and how long it has been, for a recording that is broken off. */
    private fun beat(r: Run) {
        if (_state.value.phase != RecordPhase.RUNNING) return
        val elapsed = gps.now() - r.origin
        if (elapsed - (r.tracker.points.lastOrNull()?.elapsedMs ?: 0) < BEAT_MS) return
        val point = r.tracker.beat(elapsed, strap?.state?.value?.bpm)
        val timer = timerMs()
        scope.launch(disk) { store.add(r.id, point, timer) }
    }

    private fun draw() {
        drawnAt = gps.now()
        val route = run?.tracker?.points.orEmpty().mapNotNull(TrackPoint::place)
        _state.update { it.copy(route = route, here = it.here ?: route.lastOrNull()) }
    }

    /** Only when it reads differently, and every few seconds at most; a pause shows at once. */
    private fun say() {
        val s = _state.value
        val now = gps.now()
        scope.launch {
            val w = runNote(s, units)
            val note = RunNote(words(w.title), w.text?.let { words(it) }, w.left?.let { words(it) }, w.paused, s.indoor)
            val since = now - saidAt
            if (run == null || (note == said && since < STILL_THERE_MS) || (note.paused == said?.paused && since < NOTE_MS)) return@launch
            said = note
            saidAt = now
            val line = note.text ?: if (w.paused) words(uiText(Res.string.record_paused)) else null
            gps.hold(note.copy(lock = RunLock(w.distance?.let { words(it) }, w.pace?.let { words(it) }, line, w.fromMs, w.time, w.along, w.stone)))
        }
    }

    private companion object {
        const val SHOUT_SHOWS_MS = 20_000L
        const val TICK_MS = 500L
        const val BEAT_MS = 1_000L
        const val NOTE_MS = 4_000L
        /** Reading the same, it is shown again: an iPhone takes silence for an app that is gone. */
        const val STILL_THERE_MS = 300_000L
        /** Farther off than this, the map would show another part of town. */
        private const val ROUGH_M = 1_000.0
        const val DRAW_EVERY_MS = 3_000L
        const val FORGOTTEN_MS = 600_000L
        const val STILL_MS = 10_000L
        const val STANDS_MS = 1_800_000L
        const val MOVES_ON_M = 10.0
    }
}

@Serializable
private data class Followed(val guide: Guide? = null, val way: String? = null, val ghost: GhostDto? = null, val raceFromMs: Long? = null, val raceFromS: Double = 0.0, val streets: List<RouteStreetDto> = emptyList(), val saves: Set<String> = emptySet(), val back: Boolean = false)

private fun TrackPoint.place(): Pair<Double, Double>? = lat?.let { lat -> lng?.let { lat to it } }
