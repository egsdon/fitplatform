package io.fitplatform.shared.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.plan.HeartRateZoneDto
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.GymRepository
import io.fitplatform.domain.LocalFile
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.WorkoutComparison
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.gym.Gym
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.workout_declined
import io.fitplatform.shared.resources.workout_matched
import io.fitplatform.shared.resources.workout_moved_to
import io.fitplatform.shared.resources.workout_offline
import io.fitplatform.shared.resources.workout_unmatched
import io.fitplatform.shared.resources.workout_watch_file_saved
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.todayIn
import kotlin.math.abs
import kotlin.time.Clock

data class WorkoutUiState(
    val today: LocalDate,
    val workout: PlannedWorkout? = null,
    /** True until the saved copy has been read. */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** A change is being sent. */
    val busy: Boolean = false,
    /** The run that looks like this workout, when there is one. */
    val suggested: ActivitySummary? = null,
    /** The run that completed it. */
    val matched: ActivitySummary? = null,
    val comparison: WorkoutComparison? = null,
    val comparisonLoading: Boolean = false,
    /** Runs that could be matched by hand: same sport, within a week of the planned day. */
    val candidates: List<ActivitySummary>? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    val timezone: String? = null,
    /** A downloaded workout file waiting for the user to pick where it goes. */
    val watchFile: LocalFile? = null,
    /** Your heart rate zones, for the beats a step's zone stands for; empty when they aren't known. */
    val zones: List<HeartRateZoneDto> = emptyList(),
    /** The sets written down the last time, per exercise in lower case. */
    val lifted: Map<String, List<GymSetDto>> = emptyMap(),
    /** Deleted, here or on another device. */
    val gone: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
)

class WorkoutViewModel(
    private val id: String,
    private val training: TrainingRepository,
    private val activities: ActivityRepository,
    profiles: ProfileRepository,
    private val clock: Clock = ServerClock,
    gym: GymRepository? = null,
) : ViewModel() {
    private var zone = TimeZone.currentSystemDefault()
    private val _state = MutableStateFlow(WorkoutUiState(today = clock.todayIn(zone)))
    val state: StateFlow<WorkoutUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                zone = runCatching { TimeZone.of(p.timezone) }.getOrDefault(zone)
                _state.update { it.copy(units = p.unitSystem, timezone = p.timezone, today = clock.todayIn(zone)) }
            }
        }
        if (gym != null) {
            viewModelScope.launch { gym.observe().collect { all -> _state.update { it.copy(lifted = Gym.lastTimes(all.orEmpty(), clock.now())) } } }
            viewModelScope.launch { gym.refresh() }
        }
        viewModelScope.launch { (training.runningZones() as? Outcome.Success)?.let { z -> _state.update { it.copy(zones = z.value.heartRate) } } }
        viewModelScope.launch {
            // The saved copy first, so the screen opens at once and offline; then the server's.
            val saved = training.cachedWorkout(id)
            _state.update { it.copy(loading = false) }
            if (saved != null) show(saved)
            refresh()
        }
    }

    /** On open and pull-to-refresh. */
    fun refresh() {
        if (_state.value.refreshing || _state.value.gone) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val result = training.workout(id)
            _state.update { it.copy(refreshing = false) }
            when (result) {
                is Outcome.Success -> show(result.value)
                is Outcome.Failure -> fail(result.error, offline = OFFLINE)
            }
        }
    }

    fun skip() = change { training.skip(id) }

    fun unskip() = change { training.unskip(id) }

    fun setFeeling(feeling: RunFeeling) = change { training.setFeeling(id, feeling) }

    fun move(to: LocalDate) {
        val workout = _state.value.workout ?: return
        if (to == workout.scheduledOn) return
        change(done = uiText(Res.string.workout_moved_to, TrainingFormat.date(to))) { training.move(id, to, workout.version) }
    }

    fun delete() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (val result = training.delete(id)) {
                is Outcome.Success -> _state.update { it.copy(busy = false, gone = true) }
                is Outcome.Failure -> {
                    _state.update { it.copy(busy = false) }
                    fail(result.error)
                }
            }
        }
    }

    fun matchSuggested() {
        val run = _state.value.suggested ?: return
        match(run.id)
    }

    fun match(activityId: String) = change(done = uiText(Res.string.workout_matched)) { training.match(id, activityId) }

    /** Not this run: it won't be suggested for this workout again. */
    fun declineSuggested() {
        val run = _state.value.suggested ?: return
        change(done = uiText(Res.string.workout_declined)) { training.decline(id, run.id) }
    }

    fun unmatch() = change(done = uiText(Res.string.workout_unmatched)) { training.unmatch(id) }

    /** For the run picker: brings the activity list up to date, then lists the runs that could be matched. */
    fun loadCandidates() {
        val workout = _state.value.workout ?: return
        viewModelScope.launch {
            activities.sync() // offline: the saved list is still worth showing
            val day = workout.scheduledOn
            val list = activities.observe(workout.definition.sport).first()
                .map { it to ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).date }
                .filter { (_, date) -> abs(day.daysUntil(date)) <= MAX_DAYS_APART }
                .sortedWith(compareBy({ abs(day.daysUntil(it.second)) }, { it.first.startAt }))
                .map { it.first }
            _state.update { it.copy(candidates = list) }
        }
    }

    /** Downloads the workout for a Garmin watch; the screen then asks where to save it and reports back with [watchFileHandled]. */
    fun saveForWatch() {
        val workout = _state.value.workout ?: return
        if (_state.value.busy || _state.value.watchFile != null) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val result = training.watchFile(workout)
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(watchFile = result.value) }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    fun watchFileHandled(saved: Boolean, error: UiText? = null) = _state.update { s ->
        s.copy(
            watchFile = null,
            message = error ?: s.watchFile?.takeIf { saved }?.let { uiText(Res.string.workout_watch_file_saved, it.name) },
            messageIsError = error != null,
        )
    }

    /** The days that already hold something, for choosing one to move to. */
    suspend fun busyDays(from: LocalDate, to: LocalDate) = training.busyDays(from, to)

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun change(done: UiText? = null, call: suspend () -> Outcome<PlannedWorkout>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = call()
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> {
                    show(result.value)
                    if (done != null) _state.update { it.copy(message = done, messageIsError = false) }
                }
                is Outcome.Failure -> {
                    fail(result.error)
                    // Changed on another device: show what it is now.
                    if (result.error is AppError.Conflict) refresh()
                }
            }
        }
    }

    private suspend fun show(workout: PlannedWorkout) {
        val previous = _state.value.workout
        _state.update { it.copy(workout = workout, candidates = null) }
        val suggested = workout.suggestedActivityId
            ?.takeIf { workout.status == ScheduledWorkoutStatus.PLANNED }
            ?.let { activity(it) }
        val matched = workout.completedActivityId?.let { activity(it) }
        _state.update { it.copy(suggested = suggested, matched = matched) }

        if (workout.status != ScheduledWorkoutStatus.COMPLETED) {
            _state.update { it.copy(comparison = null) }
            return
        }
        val sameMatch = previous?.completedActivityId == workout.completedActivityId && _state.value.comparison != null
        if (sameMatch && previous?.version == workout.version) return
        _state.update { it.copy(comparison = training.cachedComparison(id) ?: it.comparison?.takeIf { sameMatch }, comparisonLoading = true) }
        val result = training.comparison(id)
        _state.update { s ->
            when (result) {
                is Outcome.Success -> s.copy(comparison = result.value, comparisonLoading = false)
                is Outcome.Failure -> s.copy(comparisonLoading = false)
            }
        }
    }

    /** From the saved activity list; brought up to date once if the run isn't in it yet. */
    private suspend fun activity(id: String): ActivitySummary? =
        activities.cachedSummary(id) ?: run {
            activities.sync()
            activities.cachedSummary(id)
        }

    private fun fail(error: AppError, offline: UiText? = null) {
        if (error == AppError.NotFound) {
            _state.update { it.copy(gone = true) }
            return
        }
        val text = when {
            error == AppError.Network && offline != null -> offline
            error is AppError.Validation -> UiText.Plain(error.fieldErrors.values.firstOrNull() ?: error.userMessage())
            else -> UiText.Plain(error.userMessage())
        }
        _state.update { it.copy(message = text, messageIsError = true) }
    }

    companion object {
        /** How far apart a run and a workout can be to match by hand, as the server allows. */
        const val MAX_DAYS_APART = 7
        val OFFLINE: UiText = uiText(Res.string.workout_offline)
    }
}
