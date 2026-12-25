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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import io.fitplatform.contracts.api.plan.HeartRateZoneDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.Road
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TopPill
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.Strap
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_allow
import io.fitplatform.shared.resources.record_discard
import io.fitplatform.shared.resources.record_discard_text
import io.fitplatform.shared.resources.record_discard_title
import io.fitplatform.shared.resources.record_done
import io.fitplatform.shared.resources.record_finding
import io.fitplatform.shared.resources.record_kept
import io.fitplatform.shared.resources.record_kept_line
import io.fitplatform.shared.resources.record_options
import io.fitplatform.shared.resources.record_refused
import io.fitplatform.shared.resources.record_ride
import io.fitplatform.shared.resources.record_run
import io.fitplatform.shared.resources.record_start
import io.fitplatform.shared.resources.record_walk
import io.fitplatform.shared.streets.TerritoryState
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.Dispatchers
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
    /** On its way: the page goes on showing [run] as it ended, until the next page is there. */
    data class Sending(val run: RecordState) : Finished
    data class Sent(val activityId: String, val run: RecordState) : Finished
    data class Waiting(val run: RecordState) : Finished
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

    /** The run that just ended, while its page is still on screen. */
    private fun ended(): RecordState? = when (val f = _finished.value) {
        is Finished.Sending -> f.run
        is Finished.Sent -> f.run
        else -> null
    }

    fun timerMs() = ended()?.timerMs ?: recorder.timerMs()
    fun warmUp() = recorder.warmUp()
    fun coolDown() = recorder.coolDown()
    fun pick(sport: Sport) = recorder.pick(sport)
    fun indoors(on: Boolean) = recorder.indoors(on)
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

    /** [treadmillM]: how far the treadmill says it was. */
    fun finish(treadmillM: Double = 0.0) {
        if (state.value.saving || ended() != null) return
        val run = state.value.let { it.copy(timerMs = recorder.timerMs(), runningSince = null, saving = true, distanceM = if (it.indoor) treadmillM else it.distanceM) }
        _finished.value = Finished.Sending(run)
        viewModelScope.launch { _finished.value = recorder.finish(treadmillM)?.let { Finished.Sent(it, run) } ?: Finished.Waiting(run.copy(saving = false, speedMps = null)) }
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
    // Kept here: nothing tells a page that the phone's answer has changed.
    var allowed by remember { mutableStateOf(false) }
    val access = rememberLocationAccess { ok ->
        allowed = ok
        refused = !ok
        if (ok) vm.warmUp()
    }
    LaunchedEffect(finished) { (finished as? Finished.Sent)?.let { onOpenActivity(it.activityId) } }
    LifecycleResumeEffect(Unit) {
        allowed = access.allowed()
        if (allowed) {
            refused = false
            vm.warmUp()
        }
        onPauseOrDispose { vm.coolDown() }
    }

    val waits = finished as? Finished.Waiting
    val run = when (val f = finished) {
        is Finished.Sending -> f.run
        is Finished.Sent -> f.run
        else -> s.takeIf { it.active || it.saving }
    }
    when {
        run != null -> RunningPage(run, units, pulse.bpm.takeIf { pulse.connected }, zones, board, vm, onBack) { throwAway = true }
        waits != null -> Kept(waits, units, onBack)
        else -> Column(Modifier.fillMaxSize().background(FitColors.Ground)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(MapColors.Block)) {
                // The road stands until Start sets it going.
                if (s.indoor) Column(Modifier.fillMaxSize()) {
                    SkyScene(RoadHills, Modifier.weight(0.55f).fillMaxWidth(), living = false)
                    Road(0f, Modifier.weight(0.45f).fillMaxWidth())
                } else RecordMap(s, board, Modifier.fillMaxSize(), plain = true)
                Row(
                    Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BackButton(onBack)
                    if (!s.found && !s.indoor && allowed && finished == null) TopPill(stringResource(Res.string.record_finding))
                }
            }
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(20.dp).widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val sports = RecordSports.map { it.name to stringResource(sportName(it)) }
                FitSegments(sports, s.sport.name, { n -> vm.pick(Sport.valueOf(n)) }, container = FitColors.Raised)
                RecordToday(vm, s, units, pulse)
                rememberRecordingRisk()?.let { risk ->
                    Row(Modifier.testTag(TestTags.RECORD_RISK), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(risk.text), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        FitSecondaryButton(stringResource(risk.button), risk.open)
                    }
                }
                if (refused && !s.indoor) SmallNote(stringResource(Res.string.record_refused))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (allowed || s.indoor) {
                        FitPrimaryButton(stringResource(Res.string.record_start), vm::start, Modifier.weight(1f).testTag(TestTags.RECORD_START))
                    } else {
                        FitPrimaryButton(stringResource(Res.string.record_allow), access.ask, Modifier.weight(1f).testTag(TestTags.RECORD_ALLOW))
                    }
                    RoundButton(FitIcons.Settings, stringResource(Res.string.record_options), { options = true }, Modifier.size(56.dp).testTag(TestTags.RECORD_OPTIONS), container = FitColors.Raised)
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

/** Finished without a connection: what it was, and that it waits. */
@Composable
private fun Kept(run: Finished.Waiting, units: UnitSystem, onDone: () -> Unit) = Column(
    Modifier.fillMaxSize().background(FitColors.Ground).windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Numbers(run.run, units, null, { run.run.timerMs }, now = false)
        Text(stringResource(Res.string.record_kept), Modifier.padding(top = 26.dp).testTag(TestTags.RECORD_KEPT), style = MaterialTheme.typography.titleLarge)
        SmallNote(stringResource(Res.string.record_kept_line))
    }
    FitPrimaryButton(stringResource(Res.string.record_done), onDone, Modifier.fillMaxWidth())
}
