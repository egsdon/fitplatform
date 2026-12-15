package io.fitplatform.shared.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Profile
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.calendar.TrainingFormat
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

data class HomeState(
    val today: LocalDate,
    /** This week, from the server or as last saved on this device; null until read, or when never fetched. */
    val week: CalendarWeek? = null,
    val currentPlan: PlanSummary? = null,
    /** Whether the calendar has been read at all, saved or fetched: until then, nothing is said about today. */
    val loaded: Boolean = false,
    /** The last fetch failed for want of a connection: what is shown is as last saved. */
    val offline: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    /** Garmin's connection as last read; null until read, or when it couldn't be. */
    val garmin: IntegrationDto? = null,
) {
    val todayDay: CalendarDay? get() = week?.days?.firstOrNull { it.date == today }

    /** The next planned workout after today, this week. */
    val next: PlannedWorkout? get() = week?.days.orEmpty().filter { it.date > today }.flatMap { it.workouts }
        .firstOrNull { TrainingFormat.state(it, today) == io.fitplatform.shared.calendar.WorkoutState.PLANNED }
}

/**
 * Home: today's training and this week's, from the calendar, the profile's numbers and Garmin's connection.
 * The saved copy of the calendar shows at once.
 */
class HomeViewModel(
    private val profiles: ProfileRepository,
    private val training: TrainingRepository,
    private val integrations: IntegrationRepository,
    private val clock: Clock = Clock.System,
) : ViewModel() {
    val profile: StateFlow<Profile?> = profiles.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var zone: TimeZone = TimeZone.currentSystemDefault()
    private val _state = MutableStateFlow(HomeState(today = clock.todayIn(zone)))
    val state: StateFlow<HomeState> = _state.asStateFlow()
    private var fetchJob: Job? = null

    /** Whether today came from the server, which knows the profile's time zone for sure. */
    private var todayFromServer = false

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                zone = runCatching { TimeZone.of(p.timezone) }.getOrDefault(zone)
                _state.update { s -> s.copy(units = p.unitSystem, today = if (todayFromServer) s.today else clock.todayIn(zone)) }
            }
        }
        viewModelScope.launch { readSaved() }
    }

    fun refresh() {
        viewModelScope.launch { profiles.refresh() }
        viewModelScope.launch {
            // Not saved on the device: offline, the line says what it says when nothing is known.
            (integrations.garmin() as? Outcome.Success)?.let { r -> _state.update { it.copy(garmin = r.value) } }
        }
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val (from, to) = window()
            when (val r = training.refreshCalendar(from, to)) {
                is Outcome.Success -> {
                    r.value.today?.let { todayFromServer = true; _state.update { s -> s.copy(today = it) } }
                    _state.update { s ->
                        s.copy(
                            loaded = true,
                            offline = false,
                            week = r.value.weeks.firstOrNull { it.startsOn == TrainingFormat.monday(s.today) } ?: s.week,
                            currentPlan = r.value.currentPlan,
                        )
                    }
                }
                is Outcome.Failure -> _state.update { it.copy(loaded = true, offline = r.error == AppError.Network) }
            }
        }
    }

    private suspend fun readSaved() {
        val (from, to) = window()
        val saved = training.cachedCalendar(from, to) ?: return
        _state.update { s ->
            // A fetch that finished first is newer.
            if (s.loaded && !s.offline) s else s.copy(
                loaded = true,
                week = saved.weeks.firstOrNull { it.startsOn == TrainingFormat.monday(s.today) },
                currentPlan = saved.currentPlan,
            )
        }
    }

    private fun window(): Pair<LocalDate, LocalDate> {
        val monday = TrainingFormat.monday(_state.value.today)
        return monday to monday.plus(DatePeriod(days = 6))
    }
}
