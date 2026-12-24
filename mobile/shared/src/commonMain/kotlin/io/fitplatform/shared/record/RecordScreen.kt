package io.fitplatform.shared.record

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TopPill
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.Strap
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.LiveRunMap
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_allow
import io.fitplatform.shared.resources.record_auto_paused
import io.fitplatform.shared.resources.record_average
import io.fitplatform.shared.resources.record_card_line
import io.fitplatform.shared.resources.record_card_paused
import io.fitplatform.shared.resources.record_card_running
import io.fitplatform.shared.resources.record_discard
import io.fitplatform.shared.resources.record_discard_text
import io.fitplatform.shared.resources.record_discard_title
import io.fitplatform.shared.resources.record_done
import io.fitplatform.shared.resources.record_finding
import io.fitplatform.shared.resources.record_finish
import io.fitplatform.shared.resources.record_heart
import io.fitplatform.shared.resources.record_kept
import io.fitplatform.shared.resources.record_kept_line
import io.fitplatform.shared.resources.record_now
import io.fitplatform.shared.resources.record_options
import io.fitplatform.shared.resources.record_pause
import io.fitplatform.shared.resources.record_paused
import io.fitplatform.shared.resources.record_refused
import io.fitplatform.shared.resources.record_resume
import io.fitplatform.shared.resources.record_ride
import io.fitplatform.shared.resources.record_run
import io.fitplatform.shared.resources.record_start
import io.fitplatform.shared.resources.record_stay
import io.fitplatform.shared.resources.record_time
import io.fitplatform.shared.resources.record_walk
import io.fitplatform.shared.streets.AreaPill
import io.fitplatform.shared.streets.TerritoryState
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** What the page shows once a run is finished: the run itself, or that it waits for a connection. */
sealed interface Finished {
    data class Sent(val activityId: String) : Finished
    data object Waiting : Finished
}

class RecordViewModel(
    private val recorder: RunRecorder,
    profiles: ProfileRepository,
    private val training: TrainingRepository,
    private val settings: RecordSettings,
    private val heart: HeartStrap?,
    streets: StreetsRepository? = null,
) : ViewModel() {
    private val _cue = MutableStateFlow(settings.cue)
    val cue: StateFlow<RunCue> = _cue.asStateFlow()
    private val _strap = MutableStateFlow(settings.strap)
    val strap: StateFlow<Strap?> = _strap.asStateFlow()
    private val _live = MutableStateFlow(settings.live)
    val live: StateFlow<Boolean> = _live.asStateFlow()
    private val _autoPause = MutableStateFlow(settings.autoPause)
    val autoPause: StateFlow<Boolean> = _autoPause.asStateFlow()
    val heartRate: StateFlow<StrapState> = heart?.state ?: MutableStateFlow(StrapState())

    /** Today's planned ones the phone can follow. */
    private val _workouts = MutableStateFlow<List<WorkoutDefinition>>(emptyList())
    val workouts: StateFlow<List<WorkoutDefinition>> = _workouts.asStateFlow()
    private val _zones = MutableStateFlow<List<HeartRateZoneDto>>(emptyList())
    val zones: StateFlow<List<HeartRateZoneDto>> = _zones.asStateFlow()

    val state: StateFlow<RecordState> = recorder.state
    val units: StateFlow<UnitSystem> = profiles.observe().map { it?.unitSystem ?: UnitSystem.METRIC }.stateIn(viewModelScope, SharingStarted.Eagerly, UnitSystem.METRIC)
    /** Whose each part of town is, as last seen. */
    val board: StateFlow<TerritoryState?> = (streets?.observe() ?: flowOf(null)).map { t -> t?.let(TerritoryState::of)?.takeIf { it.shapes.isNotEmpty() } }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _finished = MutableStateFlow<Finished?>(null)
    val finished: StateFlow<Finished?> = _finished.asStateFlow()

    init {
        viewModelScope.launch { recorder.catchUp() }
        // A phone that never loaded the town has no areas to show yet.
        viewModelScope.launch { if (streets != null && streets.observe().first() == null) streets.refresh() }
        viewModelScope.launch {
            val today = ServerClock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
            _workouts.value = training.cachedCalendar(today, today)?.weeks.orEmpty().flatMap { it.days }.filter { it.date == today }.flatMap { it.workouts }
                .filter { it.status == ScheduledWorkoutStatus.PLANNED && it.definition.sport in RecordSports }.map { it.definition }
            // What is planned today is most likely what they came for.
            if (recorder.state.value.let { it.guide == null && it.race == null }) _workouts.value.firstOrNull()?.let(recorder::follow)
        }
        viewModelScope.launch { (training.runningZones() as? Outcome.Success)?.let { _zones.value = it.value.heartRate } }
    }

    fun timerMs() = recorder.timerMs()
    fun warmUp() = recorder.warmUp()
    fun coolDown() = recorder.coolDown()
    fun pick(sport: Sport) = recorder.pick(sport)
    fun follow(workout: WorkoutDefinition?) = recorder.follow(workout)
    fun nextStep() = recorder.nextStep()
    fun dropWay() = recorder.followWay(null)

    fun choose(cue: RunCue) {
        settings.cue = cue
        _cue.value = cue
        recorder.tryOut(cue)
    }

    /** Whether friends see this run while it is recorded. */
    fun showLive(on: Boolean) {
        settings.live = on
        _live.value = on
    }

    fun pauseByItself(on: Boolean) {
        settings.autoPause = on
        _autoPause.value = on
    }

    fun lookForStraps() { heart?.look() }
    fun stopLooking() { heart?.stopLooking() }

    fun use(strap: Strap?) {
        settings.strap = strap
        _strap.value = strap
        if (strap == null) heart?.disconnect() else heart?.connect(strap.id)
    }

    /** Finding the place on the page: also when it is let in later. */
    fun start() {
        _finished.value = null
        recorder.start()
    }

    fun pause() = recorder.pause()
    fun resume() = recorder.resume()
    fun discard() = recorder.discard()

    fun finish() {
        if (state.value.saving) return
        viewModelScope.launch { _finished.value = recorder.finish()?.let { Finished.Sent(it) } ?: Finished.Waiting }
    }
}

internal val RecordSports = listOf(Sport.RUNNING, Sport.WALKING, Sport.CYCLING)

@Composable
fun RecordScreen(onBack: () -> Unit, onOpenActivity: (String) -> Unit) {
    val vm = koinViewModel<RecordViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val units by vm.units.collectAsStateWithLifecycle()
    val finished by vm.finished.collectAsStateWithLifecycle()
    var refused by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var throwAway by remember { mutableStateOf(false) }
    val pulse by vm.heartRate.collectAsStateWithLifecycle()
    val board by vm.board.collectAsStateWithLifecycle()
    val zones by vm.zones.collectAsStateWithLifecycle()
    val access = rememberLocationAccess { ok ->
        refused = !ok
        if (ok) vm.warmUp()
    }
    LaunchedEffect(finished) { (finished as? Finished.Sent)?.let { onOpenActivity(it.activityId) } }
    LifecycleResumeEffect(Unit) {
        if (access.allowed()) {
            refused = false
            vm.warmUp()
        }
        onPauseOrDispose { vm.coolDown() }
    }

    Column(Modifier.fillMaxSize().background(FitColors.Ground)) {
        Box(Modifier.weight(1f).fillMaxWidth().background(MapColors.Block)) {
            // Until the phone knows better: roughly here, or else your town.
            val areas = board?.takeIf { s.sport == Sport.RUNNING }
            val here = s.here ?: s.near ?: remember(board) { board?.bounds?.let { (it.south + it.north) / 2 to (it.west + it.east) / 2 } }
            if (here != null) LiveRunMap(remember(s.route) { RouteGeometry.of(s.route) }, here, s.here != null, Modifier.fillMaxSize(), board = areas, way = remember(s.way?.line) { s.way?.let { RouteGeometry.of(decodePolyline(it.line)) } }, other = s.race?.at?.takeIf { s.race?.done == false })
            Row(
                Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BackButton(onBack)
                if (s.phase == RecordPhase.PAUSED) TopPill(stringResource(if (s.auto) Res.string.record_auto_paused else Res.string.record_paused))
                else if (!s.found && access.allowed() && !s.saving && finished == null) TopPill(stringResource(Res.string.record_finding))
                else s.here?.let { at -> areas?.let { b -> remember(b, at) { b.at(at.first, at.second) }?.let { AreaPill(it.area, b) } } }
            }
        }
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(20.dp).widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                s.active || s.saving -> {
                    s.cheer?.let { Text(LiveTalk.line(it).resolve(), Modifier.testTag(TestTags.LIVE_CHEER), style = MaterialTheme.typography.titleLarge, color = FitColors.Accent) }
                    s.race?.let { RaceCard(it) }
                    s.way?.takeIf { s.race == null || !it.done }?.let { WayCard(it, units) }
                    s.guide?.let { GuideCard(it, s, units, pulse.bpm, zones, vm::timerMs, vm::nextStep) }
                    Numbers(s, units, pulse.bpm.takeIf { pulse.connected }, vm::timerMs)
                    Buttons(s, vm) { throwAway = true }
                }
                finished == Finished.Waiting -> {
                    Text(stringResource(Res.string.record_kept), Modifier.testTag(TestTags.RECORD_KEPT), style = MaterialTheme.typography.titleLarge)
                    SmallNote(stringResource(Res.string.record_kept_line))
                    FitPrimaryButton(stringResource(Res.string.record_done), onBack, Modifier.fillMaxWidth())
                }
                else -> {
                    val sports = RecordSports.map { it.name to stringResource(sportName(it)) }
                    FitSegments(sports, s.sport.name, { n -> vm.pick(Sport.valueOf(n)) }, container = FitColors.Raised)
                    RecordToday(vm, s, units, pulse)
                    rememberRecordingRisk()?.let { risk ->
                        Row(Modifier.testTag(TestTags.RECORD_RISK), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(risk.text), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            FitSecondaryButton(stringResource(risk.button), risk.open)
                        }
                    }
                    if (refused) SmallNote(stringResource(Res.string.record_refused))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (access.allowed()) {
                            FitPrimaryButton(stringResource(Res.string.record_start), vm::start, Modifier.weight(1f).testTag(TestTags.RECORD_START))
                        } else {
                            FitPrimaryButton(stringResource(Res.string.record_allow), access.ask, Modifier.weight(1f).testTag(TestTags.RECORD_ALLOW))
                        }
                        RoundButton(FitIcons.Settings, stringResource(Res.string.record_options), { options = true }, Modifier.size(56.dp).testTag(TestTags.RECORD_OPTIONS), container = FitColors.Raised)
                    }
                }
            }
        }
    }
    if (options) RecordOptions(vm, units, pulse) { options = false }
    if (throwAway) {
        ConfirmDialog(
            stringResource(Res.string.record_discard_title), stringResource(Res.string.record_discard_text), stringResource(Res.string.record_discard),
            onConfirm = vm::discard, onDismiss = { throwAway = false },
        )
    }
}

private fun sportName(sport: Sport) = when (sport) {
    Sport.WALKING -> Res.string.record_walk
    Sport.CYCLING -> Res.string.record_ride
    else -> Res.string.record_run
}

@Composable
private fun Numbers(s: RecordState, units: UnitSystem, bpm: Int?, timer: () -> Long) {
    // The seconds move here only, so the map and the rest don't draw with them.
    var ms by remember { mutableLongStateOf(timer()) }
    LaunchedEffect(s.runningSince, s.timerMs) {
        while (true) {
            ms = timer()
            if (s.runningSince == null) break
            delay((1000 - ms % 1000).milliseconds)
        }
    }
    val meters = s.distanceM / if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    val hundredths = (meters * 100).toLong()
    val distance = UiText.Number("${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}")
    Text(
        ActivityFormat.distanceUnit(distance, units).resolve(), Modifier.testTag(TestTags.RECORD_DISTANCE),
        style = MaterialTheme.typography.displayLarge, maxLines = 1,
    )
    val average = if (ms > 0 && s.distanceM >= MIN_FOR_AVERAGE_M) s.distanceM * 1000 / ms else null
    val unit = ActivityFormat.paceOrSpeedUnit(s.sport, units).resolve()
    @Composable
    fun speed(mps: Double?) = ActivityFormat.paceOrSpeedNumber(s.sport, mps, units)?.resolve() ?: "–"
    StatGrid(
        listOf(
            StatValue(ActivityFormat.duration((ms / 1000).toDouble()).orEmpty(), stringResource(Res.string.record_time)),
            StatValue(speed(s.speedMps), stringResource(Res.string.record_now, unit)),
            if (bpm != null) StatValue(bpm.toString(), stringResource(Res.string.record_heart)) else StatValue(speed(average), stringResource(Res.string.record_average, unit)),
        ),
    )
}

@Composable
private fun Buttons(s: RecordState, vm: RecordViewModel, onDiscard: () -> Unit) {
    if (s.phase == RecordPhase.RUNNING) {
        FitSecondaryButton(stringResource(Res.string.record_pause), vm::pause, Modifier.fillMaxWidth().testTag(TestTags.RECORD_PAUSE))
        return
    }
    // Nothing measured, nothing to keep.
    val worth = s.distanceM > 0
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.auto) FitSecondaryButton(stringResource(Res.string.record_stay), vm::pause, Modifier.weight(1f).testTag(TestTags.RECORD_PAUSE), enabled = !s.saving)
        else FitSecondaryButton(stringResource(Res.string.record_resume), vm::resume, Modifier.weight(1f).testTag(TestTags.RECORD_RESUME), enabled = !s.saving)
        FitPrimaryButton(stringResource(Res.string.record_finish), vm::finish, Modifier.weight(1f).testTag(TestTags.RECORD_FINISH), enabled = worth || s.saving, loading = s.saving)
    }
    if (!s.saving) {
        TextButton(onDiscard, Modifier.fillMaxWidth().testTag(TestTags.RECORD_DISCARD)) { Text(stringResource(Res.string.record_discard), color = FitColors.Muted) }
    }
}

/** On Home while something is recorded, or waits to be sent. */
@Composable
internal fun RecordingCard(s: RecordState, units: UnitSystem, onClick: () -> Unit) {
    val distance = ActivityFormat.distanceShort(s.distanceM, units).resolve()
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.HOME_RECORDING), onClick = onClick) {
        Text(stringResource(if (s.phase == RecordPhase.PAUSED) Res.string.record_card_paused else Res.string.record_card_running, distance), style = MaterialTheme.typography.titleLarge)
        if (s.phase == RecordPhase.PAUSED) Text(stringResource(Res.string.record_card_line), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
    }
}

/** Before that, an average says nothing. */
private const val MIN_FOR_AVERAGE_M = 100.0
