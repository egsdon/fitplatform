package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanWeakSpot
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunningHabitsDto
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.resources.advice_done
import io.fitplatform.shared.resources.plan_changed_from
import io.fitplatform.shared.resources.plan_enter_usual
import io.fitplatform.shared.resources.plan_long_on_rest
import io.fitplatform.shared.resources.plan_pick_away
import io.fitplatform.shared.resources.plan_rest_too_many
import kotlin.math.roundToInt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plan.PlanPacesDto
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
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.plan_check_fields
import io.fitplatform.shared.resources.plan_choose_race_date
import io.fitplatform.shared.resources.plan_enter_minutes
import io.fitplatform.shared.resources.plan_enter_target_time
import io.fitplatform.shared.resources.plan_enter_weeks
import io.fitplatform.shared.resources.plan_paces_order
import io.fitplatform.shared.resources.plan_paused
import io.fitplatform.shared.resources.plan_resumed
import io.fitplatform.shared.resources.plan_stopped
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock

data class PlanUiState(
    val today: LocalDate,
    val plan: Plan? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
    /** A draft being added to the calendar, and then the look at what it became, until the user goes on. */
    val building: Boolean = false,
    /** Strength days a week just picked, until the plan has them. */
    val strengthAsked: Int? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    /** A discarded draft, or deleted elsewhere: nothing left to show. */
    val gone: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
)

/** One plan: a draft to review and approve, or a plan in progress to pause, resume or stop. Needs a connection. */
class PlanViewModel(
    private val id: String,
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    private val clock: Clock = ServerClock,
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

    /** Adds the draft's workouts to the calendar. */
    fun approve() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, building = true, message = null) }
        viewModelScope.launch {
            val result = training.approve(id)
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(plan = result.value) }
                is Outcome.Failure -> {
                    _state.update { it.copy(building = false) }
                    fail(result.error)
                }
            }
        }
    }

    /** The user has seen it built. */
    fun built() = _state.update { it.copy(building = false) }

    /** Strength this often from today on. */
    fun setStrength(perWeek: Int) {
        val s = _state.value
        if (s.busy || s.plan?.inputs?.strengthPerWeek == perWeek) return
        _state.update { it.copy(busy = true, strengthAsked = perWeek, message = null) }
        viewModelScope.launch {
            val result = training.setStrength(id, perWeek)
            _state.update { it.copy(busy = false, strengthAsked = null) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(plan = result.value) }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    /** The rest of the plan built anew; says from when. */
    fun reshape(change: ReshapePlanRequest) = change({ p ->
        p.inputs.reshapedFrom?.let { uiText(Res.string.plan_changed_from, Dates.dayMonthLong(it)) } ?: uiText(Res.string.advice_done)
    }) { training.reshape(id, change) }

    fun pause() = change(uiText(Res.string.plan_paused)) { training.pause(id) }

    fun resume() = change(uiText(Res.string.plan_resumed)) { training.resume(id) }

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
                    _state.update { it.copy(message = uiText(Res.string.plan_stopped), messageIsError = false) }
                    load()
                }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    /** Deletes a plan that is over. */
    fun delete() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = training.deletePast(id)
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(gone = true) }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun change(done: UiText, call: suspend () -> Outcome<Plan>) = change({ done }, call)

    private fun change(done: (Plan) -> UiText, call: suspend () -> Outcome<Plan>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = call()
            _state.update { it.copy(busy = false) }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(plan = result.value, message = done(result.value), messageIsError = false) }
                is Outcome.Failure -> fail(result.error)
            }
        }
    }

    private fun fail(error: AppError) {
        if (error == AppError.NotFound) {
            _state.update { it.copy(gone = true) }
            return
        }
        _state.update { it.copy(message = UiText.Plain(error.userMessage()), messageIsError = true) }
    }
}

data class PlansUiState(
    val plans: List<PlanSummary> = emptyList(),
    val loading: Boolean = true,
    val message: UiText? = null,
) {
    /** The one under way and drafts. */
    val open: List<PlanSummary> get() = plans.filterNot { it.status.over }

    /** Finished and stopped ones. */
    val past: List<PlanSummary> get() = plans.filter { it.status.over }
}

/** Whether nothing more comes of it. */
internal val PlanStatus.over: Boolean get() = this == PlanStatus.COMPLETED || this == PlanStatus.ABANDONED

/** Every plan, newest first: the one under way, drafts, and the history. Needs a connection. */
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
                    is Outcome.Failure -> s.copy(loading = false, message = UiText.Plain(result.error.userMessage()))
                }
            }
        }
    }

    /** Deletes a plan that is over; it leaves the list at once, and comes back if it couldn't be. */
    fun delete(id: String) {
        val before = _state.value.plans
        _state.update { s -> s.copy(plans = s.plans.filter { it.id != id }, message = null) }
        viewModelScope.launch {
            val result = training.deletePast(id)
            if (result is Outcome.Failure && result.error != AppError.NotFound) {
                _state.update { it.copy(plans = before, message = UiText.Plain(result.error.userMessage())) }
            }
        }
    }
}

/** The new-plan builder, one question at a time. Which of them a plan asks is [PlanFormState.steps]. */
enum class PlanStep {
    GOAL, NOW, WHEN, WEEK, EFFORT, EXTRAS, PACES, SUMMARY;

    /** The server's fields this step asks for, to go back to the step with a problem. */
    val fields: Set<String>
        get() = when (this) {
            GOAL -> setOf("goal", "focus")
            NOW -> setOf("currentWeeklySeconds", "longestRecentRunSeconds", "away", "usualWeeklySeconds")
            WHEN -> setOf("raceDate", "targetTimeSeconds", "weeks", "startDate")
            WEEK -> setOf("runDaysPerWeek", "restDays", "longRunDay", "wishes.maxRunSeconds")
            EFFORT -> setOf("wishes")
            EXTRAS -> setOf("strengthPerWeek")
            PACES -> setOf("paces", "recentResult")
            SUMMARY -> emptySet()
        }
}

/** Which of the three paces. */
enum class PaceKind { EASY, TEMPO, INTERVALS }

data class PlanFormState(
    val step: PlanStep = PlanStep.GOAL,
    /** Opened from [PlanStep.SUMMARY] to change an answer: on or back returns there. */
    val revisiting: Boolean = false,
    val goal: TrainingGoal = TrainingGoal.TEN_K,
    /** What a plan without a race is for. */
    val focus: PlanFocus? = null,
    val raceDate: LocalDate? = null,
    val weeks: String = "12",
    /** "h:mm:ss" or "mm:ss"; blank for none. */
    val targetTime: String = "",
    /** Null: today. */
    val startDate: LocalDate? = null,
    val runDaysPerWeek: Int = 4,
    val longRunDay: Int = 7,
    val strengthPerWeek: Int = 2,
    /** Null: the profile's rest days. */
    val restDays: Set<Int>? = null,
    val profileRestDays: Set<Int> = emptySet(),
    /** Minutes; blank to measure from recent runs. */
    val weeklyMinutes: String = "",
    val longestMinutes: String = "",
    /** Coming back: how long the break was, and minutes of running a week before it. */
    val away: TimeAway? = null,
    val usualMinutes: String = "",
    /** Something hurts, or did lately. */
    val hurts: Boolean = false,
    val effort: PlanEffort = PlanEffort.BALANCED,
    val weakSpot: PlanWeakSpot? = null,
    val hills: Boolean = true,
    /** The most time for any run but the long one; null for no limit. */
    val maxRunMinutes: Int? = null,
    /** How you ran in the last four weeks; null without a run in them, or while [habitsKnown] is false. */
    val habits: RunningHabitsDto? = null,
    val habitsKnown: Boolean = false,
    /** Whether sessions aim at [paces]; otherwise at heart-rate zones. */
    val pacesOn: Boolean = false,
    /** The paces your recent runs show until you pick others, in seconds per km. */
    val paces: PlanPacesDto = DEFAULT_PACES,
    /** Whether [paces] are still the ones from your runs. */
    val pacesFromRuns: Boolean = false,
    /** Your heart rate zones; empty when they aren't known. */
    val zones: List<HeartRateZoneDto> = emptyList(),
    /** By the server's field names. */
    val errors: Map<String, UiText> = emptyMap(),
    val submitting: Boolean = false,
    val message: UiText? = null,
    /** The draft just created, to open. */
    val createdPlanId: String? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    /** Garmin's predicted times as you copied them, race distance in meters to seconds: where a target starts. */
    val garminTimes: Map<Int, Int> = emptyMap(),
    /** How long this race and target take by your recent runs; null until the server has said. */
    val length: PlanLengthDto? = null,
) {
    /**
     * The questions this goal has; one whose answer would change nothing isn't asked. A first 5K comes with its own
     * number of runs, and without paces.
     */
    val steps: List<PlanStep>
        get() = if (goal == TrainingGoal.FIRST_FIVE_K) listOf(PlanStep.GOAL, PlanStep.WHEN, PlanStep.WEEK)
        else PlanStep.entries.filter { it != PlanStep.EFFORT || asksEffort || asksWeakSpot }

    val comesBack: Boolean get() = goal == TrainingGoal.GENERAL_FITNESS && focus == PlanFocus.COMEBACK
    private val staysTheSame: Boolean get() = goal == TrainingGoal.GENERAL_FITNESS && focus == PlanFocus.MAINTAIN

    /** Something that hurts keeps the plan careful whatever is asked, and one that stays the same doesn't grow. */
    val asksEffort: Boolean get() = !hurts && !staysTheSame
    val asksWeakSpot: Boolean get() = goal.isRace || (goal == TrainingGoal.GENERAL_FITNESS && (focus == null || focus == PlanFocus.FITNESS))
    val asksHills: Boolean get() = !hurts && !staysTheSame && !(asksWeakSpot && weakSpot == PlanWeakSpot.DISTANCE)

    /** What was asked and answered; the rest stays as every plan has it. */
    val wishes: PlanWishesDto
        get() = PlanWishesDto(
            effort = if (asksEffort) effort else PlanEffort.BALANCED,
            weakSpot = weakSpot.takeIf { asksWeakSpot },
            hills = hills || !asksHills,
            hurts = hurts,
            maxRunSeconds = maxRunMinutes?.times(60),
        )

    /** A Sunday with that many whole weeks before it: where the calendar for the race day opens. */
    fun suggestedRaceDay(today: LocalDate): LocalDate {
        val start = startDate ?: today
        val monday = TrainingFormat.monday(start.plus(DatePeriod(days = 6)))
        return monday.plus(DatePeriod(days = (length?.weeks ?: 12) * 7 - 1))
    }

    /** The days without a run in most of the last weeks, as long as the runs asked for fit beside them. */
    private val usualRestDays: Set<Int>
        get() = habits?.runDays.orEmpty().takeIf { it.size >= runDaysPerWeek }?.let { days -> (1..7).toSet() - days.toSet() }.orEmpty()

    /** Yours, the profile's, or else the days you don't usually run on. */
    val shownRestDays: Set<Int> get() = restDays ?: profileRestDays.ifEmpty { usualRestDays }

    /** The minutes a week and of the longest run shown: entered, or else measured. */
    val weeklyShown: Int? get() = weeklyMinutes.trim().toIntOrNull() ?: habits?.let { (it.weeklySeconds / 60.0).roundToInt() }
    val longestShown: Int? get() = longestMinutes.trim().toIntOrNull() ?: habits?.let { (it.longestRunSeconds / 60.0).roundToInt() }

    fun pace(kind: PaceKind): Int = when (kind) {
        PaceKind.EASY -> paces.easySecondsPerKm
        PaceKind.TEMPO -> paces.tempoSecondsPerKm
        PaceKind.INTERVALS -> paces.intervalSecondsPerKm
    }

    companion object {
        /** How long a plan without a race can be. */
        val WEEKS = 4..24
        val RUNS = 3..6

        /** What the other runs can be held to, in minutes; null for no limit. */
        val MOST_TIMES = listOf(45, 60, 90, null)

        /** Where the paces start, to be changed: 6:00, 5:00 and 4:30 a km. */
        val DEFAULT_PACES = PlanPacesDto(easySecondsPerKm = 360, tempoSecondsPerKm = 300, intervalSecondsPerKm = 270)
    }
}

/** The builder for a new plan. The server builds it as a draft, which the user reviews before approving. */
class PlanDraftViewModel(
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    progress: ProgressRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(PlanFormState())
    val state: StateFlow<PlanFormState> = _state.asStateFlow()

    /** Whether you picked a pace, and whether you chose between paces and heart rate. */
    private var picked = false
    private var chose = false

    /** What you picked yourself is no longer filled in. */
    private var pickedWeeks = false
    private var pickedRuns = false
    private var pickedLongDay = false

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p != null) _state.update { it.copy(profileRestDays = p.preferredRestDays, units = p.unitSystem) }
            }
        }
        viewModelScope.launch {
            _state.map { it.goal to TrainingFormat.parseTime(it.targetTime) }.distinctUntilChanged().collectLatest { (goal, target) ->
                _state.update { it.copy(length = null) }
                if (!TrainingFormat.isRace(goal)) return@collectLatest
                // Without an answer the calendar opens where it can; nothing else waits for it.
                (training.planLength(goal, target) as? Outcome.Success)?.let { l -> _state.update { it.copy(length = l.value) } }
            }
        }
        viewModelScope.launch { (training.runningZones() as? Outcome.Success)?.let { known(it.value) } }
        if (progress != null) {
            viewModelScope.launch { (progress.progress(12) as? Outcome.Success)?.let { known(it.value) } }
        }
    }

    /** Garmin's own race times, where you copied them: a target time starts there. This app predicts none. */
    private fun known(p: ProgressDto) = _state.update { s ->
        s.copy(garminTimes = p.timesNow.associate { it.distanceMeters.roundToInt() to it.seconds })
    }

    /** The paces your runs show are filled in, unless you were faster and picked some. */
    private fun known(z: RunningZonesDto) = _state.update { s ->
        val paces = z.paces?.takeIf { !picked }
        val h = z.habits
        s.copy(
            zones = z.heartRate, paces = paces ?: s.paces, pacesFromRuns = paces != null, pacesOn = if (paces != null && !chose) true else s.pacesOn,
            habits = h, habitsKnown = true,
            runDaysPerWeek = h?.runsPerWeek?.takeIf { !pickedRuns }?.coerceIn(PlanFormState.RUNS) ?: s.runDaysPerWeek,
            longRunDay = h?.longRunDay?.takeIf { !pickedLongDay && it !in s.profileRestDays } ?: s.longRunDay,
        )
    }

    fun update(change: (PlanFormState) -> PlanFormState) = _state.update { change(it).copy(message = null) }

    /** Another race has another time to aim for, and another purpose its own usual length. */
    fun pickGoal(goal: TrainingGoal, focus: PlanFocus? = null) = update { s ->
        val on = if (goal == TrainingGoal.GENERAL_FITNESS) focus ?: PlanFocus.FITNESS else null
        s.copy(
            goal = goal, focus = on, targetTime = if (goal == s.goal) s.targetTime else "",
            weeks = if (pickedWeeks) s.weeks else usualWeeks(on, s.away), errors = s.errors - "goal" - "focus",
        )
    }

    private fun usualWeeks(focus: PlanFocus?, away: TimeAway?) =
        ((if (focus == PlanFocus.COMEBACK) away?.usualWeeks else null) ?: focus?.usualWeeks ?: PlanFocus.FITNESS.usualWeeks).toString()

    fun setAway(away: TimeAway) = update { s ->
        s.copy(away = away, weeks = if (pickedWeeks) s.weeks else usualWeeks(s.focus, away), errors = s.errors - "away")
    }

    fun setWeeks(weeks: Int) {
        pickedWeeks = true
        update { it.copy(weeks = weeks.toString(), errors = it.errors - "weeks") }
    }

    fun setRuns(perWeek: Int) {
        pickedRuns = true
        update { it.copy(runDaysPerWeek = perWeek, errors = it.errors - "runDaysPerWeek" - "restDays") }
    }

    fun setLongRunDay(day: Int) {
        pickedLongDay = true
        update { it.copy(longRunDay = day, errors = it.errors - "longRunDay") }
    }

    private var started = false

    /** The goal was picked before the builder opened: on with the next question. Only once, however often the page comes back. */
    fun startWith(goal: TrainingGoal, focus: PlanFocus? = null) {
        if (started) return
        started = true
        pickGoal(goal, focus)
        // Fitter how? That is still to pick.
        if (goal != TrainingGoal.GENERAL_FITNESS || focus != null) update { it.copy(step = it.steps[1]) }
    }

    fun toggleRestDay(day: Int) = update { s ->
        val days = s.shownRestDays
        s.copy(restDays = if (day in days) days - day else days + day, errors = s.errors - "restDays" - "longRunDay")
    }

    fun usePaces(on: Boolean) {
        chose = true
        update { it.copy(pacesOn = on, errors = it.errors - "paces") }
    }

    fun setPace(kind: PaceKind, secondsPerKm: Int) {
        picked = true
        update { s ->
            val p = s.paces
            s.copy(
                paces = when (kind) {
                    PaceKind.EASY -> p.copy(easySecondsPerKm = secondsPerKm)
                    PaceKind.TEMPO -> p.copy(tempoSecondsPerKm = secondsPerKm)
                    PaceKind.INTERVALS -> p.copy(intervalSecondsPerKm = secondsPerKm)
                },
                pacesFromRuns = false, errors = s.errors - "paces",
            )
        }
    }

    /** On to the next question once this one is answered; the last one makes the plan. */
    fun next() {
        val s = _state.value
        val problems = problems(s).filterKeys { it in s.step.fields }
        if (problems.isNotEmpty()) {
            _state.update { it.copy(errors = it.errors + problems, message = null) }
            return
        }
        val following = if (s.revisits) {
            // The new answer may have opened another question, such as a race's day.
            stepOf(s, problems(s).keys) ?: PlanStep.SUMMARY
        } else {
            s.steps.getOrNull(s.steps.indexOf(s.step) + 1)
        }
        if (following == null) submit() else _state.update { it.copy(step = following, revisiting = s.revisits && following != PlanStep.SUMMARY, errors = it.errors - s.step.fields, message = null) }
    }

    /** Back a question; false on the first, which leaves the builder. */
    fun back(): Boolean {
        val s = _state.value
        val previous = if (s.revisits) PlanStep.SUMMARY else s.steps.getOrNull(s.steps.indexOf(s.step) - 1) ?: return false
        _state.update { it.copy(step = previous, revisiting = false, message = null) }
        return true
    }

    private val PlanFormState.revisits: Boolean get() = revisiting && step != PlanStep.SUMMARY && PlanStep.SUMMARY in steps

    /** To a question; from the plan as it stands so far, to come back to it. */
    fun goTo(step: PlanStep) = _state.update { it.copy(step = step, revisiting = it.step == PlanStep.SUMMARY, message = null) }

    /** What can be told before asking the server, by its field names. */
    private fun problems(s: PlanFormState): Map<String, UiText> = buildMap {
        val race = TrainingFormat.isRace(s.goal)
        if (race && s.raceDate == null) put("raceDate", uiText(Res.string.plan_choose_race_date))
        if (s.comesBack && s.away == null) put("away", uiText(Res.string.plan_pick_away))
        if (s.comesBack && (s.usualMinutes.trim().toIntOrNull() ?: 0) <= 0) put("usualWeeklySeconds", uiText(Res.string.plan_enter_usual))
        val runs = if (s.goal == TrainingGoal.FIRST_FIVE_K) 3 else s.runDaysPerWeek
        if (7 - s.shownRestDays.size < runs) put("restDays", uiText(Res.string.plan_rest_too_many, runs))
        else if (s.goal != TrainingGoal.FIRST_FIVE_K && s.longRunDay in s.shownRestDays) put("longRunDay", uiText(Res.string.plan_long_on_rest))
        if (s.goal == TrainingGoal.GENERAL_FITNESS && s.weeks.trim().toIntOrNull() == null) put("weeks", uiText(Res.string.plan_enter_weeks))
        if (race && s.targetTime.isNotBlank() && TrainingFormat.parseTime(s.targetTime) == null) put("targetTimeSeconds", uiText(Res.string.plan_enter_target_time))
        if (s.pacesOn && s.goal != TrainingGoal.FIRST_FIVE_K) {
            val p = s.paces
            if (p.intervalSecondsPerKm > p.tempoSecondsPerKm || p.tempoSecondsPerKm > p.easySecondsPerKm) put("paces", uiText(Res.string.plan_paces_order))
        }
        listOf("currentWeeklySeconds" to s.weeklyMinutes, "longestRecentRunSeconds" to s.longestMinutes).forEach { (field, text) ->
            if (text.isNotBlank() && (text.trim().toIntOrNull() ?: -1) < 0) put(field, uiText(Res.string.plan_enter_minutes))
        }
    }

    /** The first question with a problem: where the builder goes back to. */
    private fun stepOf(s: PlanFormState, fields: Set<String>): PlanStep? =
        s.steps.firstOrNull { step -> fields.any { it in step.fields || it.substringBefore('.') in step.fields } }

    fun submit() {
        val s = _state.value
        if (s.submitting) return
        val errors = problems(s)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors, message = uiText(Res.string.plan_check_fields), step = stepOf(s, errors.keys) ?: it.step, revisiting = false) }
            return
        }
        val race = TrainingFormat.isRace(s.goal)
        val first = s.goal == TrainingGoal.FIRST_FIVE_K
        _state.update { it.copy(submitting = true, errors = emptyMap(), message = null) }
        viewModelScope.launch {
            val outcome = training.createDraft(
                PlanDraftInput(
                    goal = s.goal,
                    raceDate = s.raceDate.takeIf { race },
                    weeks = if (race || first) null else s.weeks.trim().toInt(),
                    targetTimeSeconds = s.targetTime.takeIf { race && it.isNotBlank() }?.let(TrainingFormat::parseTime),
                    startDate = s.startDate,
                    runDaysPerWeek = if (first) 3 else s.runDaysPerWeek,
                    // The profile's are the server's to look up; the ones from your runs it can't know you saw.
                    restDays = s.restDays ?: s.shownRestDays.takeIf { s.profileRestDays.isEmpty() && it.isNotEmpty() },
                    longRunDay = if (first) (7 downTo 1).firstOrNull { it !in s.shownRestDays } ?: 7 else s.longRunDay,
                    strengthPerWeek = if (first) 0 else s.strengthPerWeek,
                    currentWeeklySeconds = s.weeklyMinutes.trim().toIntOrNull()?.times(60),
                    longestRecentRunSeconds = s.longestMinutes.trim().toIntOrNull()?.times(60),
                    paces = s.paces.takeIf { s.pacesOn && !first },
                    focus = s.focus.takeIf { s.goal == TrainingGoal.GENERAL_FITNESS },
                    wishes = if (first) PlanWishesDto() else s.wishes,
                    away = s.away.takeIf { s.comesBack },
                    usualWeeklySeconds = if (s.comesBack) s.usualMinutes.trim().toIntOrNull()?.times(60) else null,
                ),
            )
            _state.update { st ->
                when (outcome) {
                    is Outcome.Success -> st.copy(submitting = false, createdPlanId = outcome.value.summary.id)
                    is Outcome.Failure -> {
                        val error = outcome.error
                        if (error is AppError.Validation) {
                            st.copy(
                                submitting = false,
                                errors = error.fieldErrors.mapValues { (_, v) -> UiText.Plain(v) },
                                message = error.message?.let(UiText::Plain) ?: uiText(Res.string.plan_check_fields),
                                step = stepOf(st, error.fieldErrors.keys) ?: st.step,
                                revisiting = false,
                            )
                        } else {
                            st.copy(submitting = false, message = UiText.Plain(error.userMessage()))
                        }
                    }
                }
            }
        }
    }

    /** After opening the created draft, so going back to the form doesn't open it again. */
    fun opened() = _state.update { it.copy(createdPlanId = null) }
}
