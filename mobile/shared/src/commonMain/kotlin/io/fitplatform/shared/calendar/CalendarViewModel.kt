package io.fitplatform.shared.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

data class CalendarUiState(
    val today: LocalDate,
    /** The Monday of the week on screen. */
    val weekStart: LocalDate,
    val weeks: Map<LocalDate, CalendarWeek> = emptyMap(),
    val currentPlan: PlanSummary? = null,
    /** False until the saved copy has been read once. */
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    val message: String? = null,
    val messageIsError: Boolean = false,
) {
    val week: CalendarWeek? get() = weeks[weekStart]
    val isThisWeek: Boolean get() = weekStart == TrainingFormat.monday(today)
}

/**
 * One week at a time. Opening a week shows its saved copy at once and fetches it with two weeks either side, so
 * paging nearby is instant and those weeks open offline later.
 */
class CalendarViewModel(
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private var zone: TimeZone = TimeZone.currentSystemDefault()
    private val _state = MutableStateFlow(clock.todayIn(zone).let { CalendarUiState(today = it, weekStart = TrainingFormat.monday(it)) })
    val state: StateFlow<CalendarUiState> = _state.asStateFlow()
    private var fetchJob: Job? = null

    /** Mondays fetched while this screen has been open. */
    private val fetched = mutableSetOf<LocalDate>()

    /** Whether the current plan has come from the server yet; a saved copy's is older. */
    private var planFetched = false

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                zone = runCatching { TimeZone.of(p.timezone) }.getOrDefault(zone)
                _state.update { it.copy(units = p.unitSystem) }
            }
        }
        // Only the saved copy here: the screen fetches when it appears (refresh).
        viewModelScope.launch { readSaved(_state.value.weekStart) }
    }

    fun previousWeek() = showWeek(_state.value.weekStart.minus(DatePeriod(days = 7)))

    fun nextWeek() = showWeek(_state.value.weekStart.plus(DatePeriod(days = 7)))

    fun thisWeek() = showWeek(TrainingFormat.monday(_state.value.today))

    fun showWeek(monday: LocalDate) {
        _state.update { it.copy(weekStart = monday) }
        if (monday in fetched) return
        viewModelScope.launch { readSaved(monday) }
        fetch(monday)
    }

    /** On resume and pull-to-refresh: fetch the weeks around the one on screen again. */
    fun refresh() = fetch(_state.value.weekStart)

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private suspend fun readSaved(monday: LocalDate) {
        val (from, to) = window(monday)
        val saved = training.cachedCalendar(from, to)
        _state.update { s ->
            if (saved == null) {
                s.copy(loaded = true)
            } else {
                s.copy(
                    loaded = true,
                    // Weeks fetched in the meantime are newer than the saved copy.
                    weeks = saved.weeks.associateBy { it.startsOn } + s.weeks,
                    currentPlan = if (planFetched) s.currentPlan else saved.currentPlan,
                )
            }
        }
    }

    private fun fetch(monday: LocalDate) {
        val (from, to) = window(monday)
        fetchJob?.cancel()
        _state.update { it.copy(refreshing = true) }
        fetchJob = viewModelScope.launch {
            val result = training.refreshCalendar(from, to)
            if (result is Outcome.Success) {
                fetched += result.value.weeks.map { it.startsOn }
                planFetched = true
            }
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(
                        loaded = true,
                        refreshing = false,
                        today = result.value.today ?: s.today,
                        weeks = s.weeks + result.value.weeks.associateBy { it.startsOn },
                        currentPlan = result.value.currentPlan,
                        message = s.message.takeUnless { s.messageIsError },
                    )
                    is Outcome.Failure -> s.copy(
                        refreshing = false,
                        message = if (result.error == AppError.Network) OFFLINE else result.error.userMessage(),
                        messageIsError = true,
                    )
                }
            }
        }
    }

    /** Two weeks either side of the week starting [monday]. */
    private fun window(monday: LocalDate) = monday.minus(DatePeriod(days = 14)) to monday.plus(DatePeriod(days = 20))

    companion object {
        const val OFFLINE = "Offline. Showing the calendar as last saved on this device."
    }
}
