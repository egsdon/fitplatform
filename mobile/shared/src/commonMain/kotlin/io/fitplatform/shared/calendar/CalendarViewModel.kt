package io.fitplatform.shared.calendar

import io.fitplatform.domain.CalendarDay
import io.fitplatform.shared.widget.HomeWidgets
import io.fitplatform.shared.reminders.MorningReminders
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
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.calendar_offline
import io.fitplatform.shared.uiText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

enum class CalendarMode { WEEK, MONTH }

data class CalendarUiState(
    val today: LocalDate,
    /** The Monday of the week on screen. */
    val weekStart: LocalDate,
    val mode: CalendarMode = CalendarMode.WEEK,
    /** The first day of the month on screen in [CalendarMode.MONTH]. */
    val month: LocalDate = TrainingFormat.firstOfMonth(today),
    val weeks: Map<LocalDate, CalendarWeek> = emptyMap(),
    val currentPlan: PlanSummary? = null,
    /** Whether anything has said yet if there is a plan: the saved copy or the server. */
    val planKnown: Boolean = false,
    /** False until the saved copy has been read once. */
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
) {
    /** No plan runs: the page is for starting one. */
    val withoutPlan: Boolean get() = planKnown && currentPlan == null

    /** The days from today on with a workout of your own. */
    val coming: List<CalendarDay> get() = weeks.values.flatMap { it.days }.filter { it.date >= today && it.workouts.isNotEmpty() }.sortedBy { it.date }

    val week: CalendarWeek? get() = weeks[weekStart]
    val isThisWeek: Boolean get() = weekStart == TrainingFormat.monday(today)
    val isThisMonth: Boolean get() = month == TrainingFormat.firstOfMonth(today)
    val isCurrent: Boolean get() = if (mode == CalendarMode.WEEK) isThisWeek else isThisMonth

    /** The Mondays of the month on screen: each row of the month grid. */
    val monthMondays: List<LocalDate> get() = TrainingFormat.monthMondays(month)
}

/**
 * A week or a month at a time. Opening one shows its saved copy at once and fetches it with weeks either side, so
 * paging nearby is instant and those weeks open offline later.
 */
class CalendarViewModel(
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    private val clock: Clock = Clock.System,
    private val reminders: MorningReminders? = null,
    private val widgets: HomeWidgets? = null,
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
        viewModelScope.launch { readSaved(_state.value) }
    }

    /** The previous week or month, by mode; likewise [next] and [current]. */
    fun previous() = if (_state.value.mode == CalendarMode.WEEK) previousWeek() else showMonth(_state.value.month.minus(DatePeriod(months = 1)))

    fun next() = if (_state.value.mode == CalendarMode.WEEK) nextWeek() else showMonth(_state.value.month.plus(DatePeriod(months = 1)))

    fun current() = if (_state.value.mode == CalendarMode.WEEK) thisWeek() else showMonth(_state.value.today)

    fun previousWeek() = showWeek(_state.value.weekStart.minus(DatePeriod(days = 7)))

    fun nextWeek() = showWeek(_state.value.weekStart.plus(DatePeriod(days = 7)))

    fun thisWeek() = showWeek(TrainingFormat.monday(_state.value.today))

    fun showWeek(monday: LocalDate) = show { it.copy(mode = CalendarMode.WEEK, weekStart = monday) }

    /** The month holding [date]. */
    fun showMonth(date: LocalDate) = show { it.copy(mode = CalendarMode.MONTH, month = TrainingFormat.firstOfMonth(date)) }

    /**
     * Switches between week and month. A month opens on the one holding most of the week on screen (its Thursday);
     * a week opens on this week if the month holds today, otherwise on the month's first week.
     */
    fun setMode(mode: CalendarMode) {
        val s = _state.value
        if (mode == s.mode) return
        when (mode) {
            CalendarMode.MONTH -> showMonth(s.weekStart.plus(DatePeriod(days = 3)))
            CalendarMode.WEEK -> showWeek(TrainingFormat.monday(if (s.isThisMonth) s.today else s.month))
        }
    }

    /** A day tapped in the month: its week. */
    fun openDay(date: LocalDate) = showWeek(TrainingFormat.monday(date))

    /** On resume and pull-to-refresh: fetch the weeks on screen and around them again. */
    fun refresh() = fetch(_state.value)

    private fun show(change: (CalendarUiState) -> CalendarUiState) {
        val next = _state.updateAndGet(change)
        if (mondaysOnScreen(next).all { it in fetched }) return
        viewModelScope.launch { readSaved(next) }
        fetch(next)
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private suspend fun readSaved(on: CalendarUiState) {
        val (from, to) = window(on)
        val saved = training.cachedCalendar(from, to)
        _state.update { s ->
            if (saved == null) {
                s.copy(loaded = true)
            } else {
                s.copy(
                    loaded = true,
                    planKnown = true,
                    // Weeks fetched in the meantime are newer than the saved copy.
                    weeks = saved.weeks.associateBy { it.startsOn } + s.weeks,
                    currentPlan = if (planFetched) s.currentPlan else saved.currentPlan,
                )
            }
        }
    }

    private fun fetch(on: CalendarUiState) {
        val (from, to) = window(on)
        fetchJob?.cancel()
        _state.update { it.copy(refreshing = true) }
        fetchJob = viewModelScope.launch {
            val result = training.refreshCalendar(from, to)
            if (result is Outcome.Success) {
                fetched += result.value.weeks.map { it.startsOn }
                planFetched = true
                reminders?.let { r -> viewModelScope.launch { r.refreshQuietly() } }
                widgets?.update()
            }
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.withoutOldWeek(result.value.currentPlan).copy(
                        loaded = true,
                        planKnown = true,
                        refreshing = false,
                        today = result.value.today ?: s.today,
                        weeks = s.weeks + result.value.weeks.associateBy { it.startsOn },
                        currentPlan = result.value.currentPlan,
                        message = s.message.takeUnless { s.messageIsError },
                    )
                    is Outcome.Failure -> s.copy(
                        refreshing = false,
                        message = if (result.error == AppError.Network) OFFLINE else UiText.Plain(result.error.userMessage()),
                        messageIsError = true,
                    )
                }
            }
        }
    }

    /** A plan that is gone takes the week or month it was looked at with it: the next one starts on this week. */
    private fun CalendarUiState.withoutOldWeek(now: PlanSummary?) =
        if (currentPlan != null && now == null) copy(mode = CalendarMode.WEEK, weekStart = TrainingFormat.monday(today)) else this

    private fun mondaysOnScreen(s: CalendarUiState) = if (s.mode == CalendarMode.WEEK) listOf(s.weekStart) else s.monthMondays

    /**
     * What to fetch for what is on screen: a week with two weeks either side, or a month's weeks with one either
     * side (at most 8 weeks, within the server's 100 days). Without a plan, the eight weeks ahead: your own workouts.
     */
    private fun window(s: CalendarUiState): Pair<LocalDate, LocalDate> {
        val mondays = mondaysOnScreen(s)
        val around = if (s.mode == CalendarMode.WEEK) 14 else 7
        val ahead = if (s.withoutPlan && s.mode == CalendarMode.WEEK) 56 else around
        return mondays.first().minus(DatePeriod(days = around)) to mondays.last().plus(DatePeriod(days = 6 + ahead))
    }

    companion object {
        val OFFLINE: UiText = uiText(Res.string.calendar_offline)
    }
}
