package io.fitplatform.shared.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanDraftInput
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

data class PlanUiState(
    val today: LocalDate,
    val plan: Plan? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val units: UnitSystem = UnitSystem.METRIC,
    /** A discarded draft, or deleted elsewhere: nothing left to show. */
    val gone: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
)

/** One plan: a draft to review and approve, or a plan in progress to pause, resume or stop. Needs a connection. */
class PlanViewModel(
    private val id: String,
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private val _state = MutableStateFlow(PlanUiState(today = clock.todayIn(TimeZone.currentSystemDefault())))
    val state: StateFlow<PlanUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                val zone = runCatching { TimeZone.of(p.timezone) }.getOrNull() ?: return@collect
                _state.update { it.copy(units = p.unitSystem, today = clock.todayIn(zone)) }
            }
        }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = training.plan(id)
            _state.update { it.copy(loading = false) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(plan = result.value) }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    fun approve() = change("Approved. Its workouts are on your calendar.") { training.approve(id) }

    fun pause() = change("Paused. Resume it when you're ready.") { training.pause(id) }

    fun resume() = change("Resumed.") { training.resume(id) }

    /** Discards a draft; ends a plan in progress, removing its workouts from today on. */
    fun stop() {
        val plan = _state.value.plan ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = training.stop(id)
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> if (plan.summary.status == PlanStatus.DRAFT) {
                    _state.update { it.copy(gone = true) }
                } else {
                    _state.update { it.copy(message = "Plan stopped. Its workouts from today on are off your calendar.", messageIsError = false) }
                    load()
                }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun change(done: String, call: suspend () -> Outcome<Plan>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = call()
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(plan = result.value, message = done, messageIsError = false) }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    private fun fail(error: AppError) {
        if (error == AppError.NotFound) {
            _state.update { it.copy(gone = true) }
            return
        }
        _state.update { it.copy(message = error.userMessage(), messageIsError = true) }
    }
}

data class PlansUiState(
    val plans: List<PlanSummary> = emptyList(),
    val loading: Boolean = true,
    val message: String? = null,
)

/** Every plan, newest first: drafts not yet approved and plans that have ended. Needs a connection. */
class PlansViewModel(private val training: TrainingRepository) : ViewModel() {
    private val _state = MutableStateFlow(PlansUiState())
    val state: StateFlow<PlansUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = training.plans()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(plans = result.value, loading = false, message = null)
                    is Outcome.Failure -> s.copy(loading = false, message = result.error.userMessage())
                }
            }
        }
    }
}

/** A recent race or time trial, for the plan's paces. */
enum class ResultDistance(val meters: Int, val label: String) {
    FIVE_K(5_000, "5K"),
    TEN_K(10_000, "10K"),
    HALF_MARATHON(21_097, "Half marathon"),
    MARATHON(42_195, "Marathon"),
}

data class PlanFormState(
    val goal: TrainingGoal = TrainingGoal.TEN_K,
    val raceDate: LocalDate? = null,
    val weeks: String = "12",
    /** "h:mm:ss" or "mm:ss"; blank for none. */
    val targetTime: String = "",
    /** Null: today. */
    val startDate: LocalDate? = null,
    val runDaysPerWeek: Int = 4,
    val longRunDay: Int = 7,
    /** Null: the profile's rest days. */
    val restDays: Set<Int>? = null,
    val profileRestDays: Set<Int> = emptySet(),
    /** Minutes; blank to measure from recent runs. */
    val weeklyMinutes: String = "",
    val longestMinutes: String = "",
    val resultDistance: ResultDistance? = null,
    val resultTime: String = "",
    /** By the server's field names. */
    val errors: Map<String, String> = emptyMap(),
    val submitting: Boolean = false,
    val message: String? = null,
    /** The draft just created, to open. */
    val createdPlanId: String? = null,
) {
    val shownRestDays: Set<Int> get() = restDays ?: profileRestDays
}

/** The form for a new plan. The server builds it as a draft, which the user reviews before approving. */
class PlanDraftViewModel(private val training: TrainingRepository, profiles: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(PlanFormState())
    val state: StateFlow<PlanFormState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p != null) _state.update { it.copy(profileRestDays = p.preferredRestDays) }
            }
        }
    }

    fun update(change: (PlanFormState) -> PlanFormState) = _state.update { change(it).copy(message = null) }

    fun toggleRestDay(day: Int) = update { s ->
        val days = s.shownRestDays
        s.copy(restDays = if (day in days) days - day else days + day)
    }

    fun submit() {
        val s = _state.value
        if (s.submitting) return
        val errors = mutableMapOf<String, String>()
        val race = TrainingFormat.isRace(s.goal)
        if (race && s.raceDate == null) errors["raceDate"] = "Choose the race date"
        val weeks = if (race) null else s.weeks.trim().toIntOrNull().also { if (it == null) errors["weeks"] = "Enter a number of weeks" }
        val target = s.targetTime.takeIf { race && it.isNotBlank() }?.let { text ->
            TrainingFormat.parseTime(text).also { if (it == null) errors["targetTimeSeconds"] = "Use h:mm:ss, for example 1:45:00" }
        }
        val weekly = minutes(s.weeklyMinutes, "currentWeeklySeconds", errors)
        val longest = minutes(s.longestMinutes, "longestRecentRunSeconds", errors)
        val result = s.resultDistance?.let { distance ->
            val seconds = TrainingFormat.parseTime(s.resultTime)
            if (seconds == null) errors["recentResult"] = "Enter your time, for example 24:30"
            seconds?.let { distance.meters to it }
        }
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors, message = "Check the highlighted fields.") }
            return
        }
        _state.update { it.copy(submitting = true, errors = emptyMap(), message = null) }
        viewModelScope.launch {
            val outcome = training.createDraft(
                PlanDraftInput(
                    goal = s.goal,
                    raceDate = s.raceDate.takeIf { race },
                    weeks = weeks,
                    targetTimeSeconds = target,
                    startDate = s.startDate,
                    runDaysPerWeek = s.runDaysPerWeek,
                    restDays = s.restDays,
                    longRunDay = s.longRunDay,
                    currentWeeklySeconds = weekly,
                    longestRecentRunSeconds = longest,
                    recentResult = result,
                ),
            )
            _state.update { st ->
                when (outcome) {
                    is Outcome.Success -> st.copy(submitting = false, createdPlanId = outcome.value.summary.id)
                    is Outcome.Failure -> {
                        val error = outcome.error
                        if (error is AppError.Validation) {
                            st.copy(submitting = false, errors = error.fieldErrors, message = error.message ?: "Check the highlighted fields.")
                        } else {
                            st.copy(submitting = false, message = error.userMessage())
                        }
                    }
                }
            }
        }
    }

    /** After opening the created draft, so going back to the form doesn't open it again. */
    fun opened() = _state.update { it.copy(createdPlanId = null) }

    private fun minutes(text: String, field: String, errors: MutableMap<String, String>): Int? {
        if (text.isBlank()) return null
        val minutes = text.trim().toIntOrNull()
        if (minutes == null || minutes < 0) {
            errors[field] = "Enter whole minutes"
            return null
        }
        return minutes * 60
    }
}
