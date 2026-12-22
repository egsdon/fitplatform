package io.fitplatform.shared.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.SkyNow
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.JourneyRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Place
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.WeatherRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.race_tip_carbs
import io.fitplatform.shared.resources.race_tip_drink
import io.fitplatform.shared.resources.race_tip_eat
import io.fitplatform.shared.resources.race_tip_kit
import io.fitplatform.shared.resources.race_tip_legs
import io.fitplatform.shared.resources.race_tip_morning
import io.fitplatform.shared.resources.race_tip_nothing_new
import io.fitplatform.shared.resources.race_tip_sleep
import io.fitplatform.shared.resources.race_tip_way
import io.fitplatform.shared.sky.SunTimes
import io.fitplatform.shared.sky.sky
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.StringResource

/** How the target time is spread over the race. */
enum class Pacing { EVEN, FASTER_FINISH }

/** A point of the race: how far, [clock] seconds after the start, and the pace of the stretch up to it. */
data class Split(val meters: Double, val clock: Int, val secondsPerKm: Int, val finish: Boolean)

object Race {
    /** From the first day of the plan (0) to the race (1). */
    fun progress(p: PlanSummary, today: LocalDate): Float {
        val race = p.raceDate ?: return 0f
        val whole = p.startDate.daysUntil(race)
        return if (whole <= 0) 1f else (p.startDate.daysUntil(today).toFloat() / whole).coerceIn(0f, 1f)
    }

    /** The sky of the race's own morning: before dawn as the plan starts, lighter day by day, the sun up at the race. */
    fun sky(race: LocalDate, progress: Float, zone: TimeZone, place: Place?, weather: DayWeather?, living: Boolean): SkyNow {
        val day = SunTimes.sky(race.atTime(9, 0).toInstant(zone), zone, place)
        return SkyNow(day.copy(hour = day.sunrise + BEFORE + (AFTER - BEFORE) * progress), weather?.kind.sky(), living)
    }

    /** Every kilometre or mile, and the finish, for a race run in [target] seconds. */
    fun splits(meters: Int, target: Int, pacing: Pacing, units: UnitSystem): List<Split> {
        val unit = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
        // A finish less than fifty metres after a mark is that mark.
        val marks = generateSequence(unit) { it + unit }.takeWhile { it < meters - 50 }.toList() + meters.toDouble()
        var last = 0.0
        var lastAt = 0.0
        return marks.mapIndexed { i, m ->
            val at = timeAt(m / meters, target, pacing)
            Split(m, at.roundToInt(), ((at - lastAt) / (m - last) * 1000).roundToInt(), i == marks.lastIndex).also {
                last = m
                lastAt = at
            }
        }
    }

    /** Seconds after the start at [share] of the way. With a faster finish the pace goes from 2 % slower to 2 % faster. */
    private fun timeAt(share: Double, target: Int, pacing: Pacing): Double =
        target * if (pacing == Pacing.EVEN) share else share + 0.02 * (share - share * share)

    /** The ones worth remembering: all of a short race, every fifth of a long one, and the finish. */
    fun shown(splits: List<Split>): List<Split> = if (splits.size <= 11) splits else splits.filterIndexed { i, s -> s.finish || (i + 1) % 5 == 0 }

    /** Workouts still to do before the race. */
    fun toDo(plan: Plan, today: LocalDate): List<PlannedWorkout> {
        val race = plan.summary.raceDate ?: return emptyList()
        return plan.weeks.flatMap { it.workouts }
            .filter { it.scheduledOn < race && !it.isStrength && it.role != WorkoutRole.RACE && TrainingFormat.state(it, today) == WorkoutState.PLANNED }.sortedBy { it.scheduledOn }
    }

    /** How far ahead a day's weather is forecast. */
    const val FORECAST_DAYS = 15

    /** From here on the page goes day by day. */
    const val LAST_DAYS = 7

    /** The last week, the race its last day, each with the plan's workouts. */
    fun week(plan: Plan, race: LocalDate): List<Pair<LocalDate, List<PlannedWorkout>>> {
        val byDay = plan.weeks.flatMap { it.workouts }.groupBy { it.scheduledOn }
        return (LAST_DAYS - 1 downTo 0).map { ago -> race.minus(DatePeriod(days = ago)).let { it to byDay[it].orEmpty() } }
    }

    /** The one thing to see to [toGo] days before the race. A long race, over an hour and a half, needs its stores filled. */
    fun tip(toGo: Int, goal: TrainingGoal): StringResource? {
        val long = goal == TrainingGoal.HALF_MARATHON || goal == TrainingGoal.MARATHON
        return when (toGo) {
            6 -> Res.string.race_tip_sleep
            5 -> Res.string.race_tip_nothing_new
            4 -> Res.string.race_tip_way
            3 -> if (long) Res.string.race_tip_drink else Res.string.race_tip_legs
            2 -> if (long) Res.string.race_tip_carbs else Res.string.race_tip_eat
            1 -> Res.string.race_tip_kit
            0 -> Res.string.race_tip_morning
            else -> null
        }
    }

    /** Hours from sunrise. */
    private const val BEFORE = -1.25f
    private const val AFTER = 1.45f
}

data class RaceUiState(
    val loading: Boolean = true,
    val plan: Plan? = null,
    val today: LocalDate,
    val zone: TimeZone = TimeZone.currentSystemDefault(),
    val units: UnitSystem = UnitSystem.METRIC,
    val place: Place? = null,
    val weather: DayWeather? = null,
    val message: UiText? = null,
    val letter: LetterState = LetterState(),
)

/** The race a plan leads up to. */
class RaceViewModel(
    private val id: String,
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    private val weather: WeatherRepository,
    private val sky: SkySettings,
    private val clock: Clock = ServerClock,
    private val letters: JourneyRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(RaceUiState(today = clock.todayIn(TimeZone.currentSystemDefault()), place = sky.place))
    val state: StateFlow<RaceUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                val zone = runCatching { TimeZone.of(p.timezone) }.getOrNull() ?: TimeZone.currentSystemDefault()
                _state.update { it.copy(units = p.unitSystem, zone = zone, today = clock.todayIn(zone)) }
            }
        }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, message = null) }
        viewModelScope.launch {
            when (val r = training.plan(id)) {
                is Outcome.Success -> {
                    _state.update { it.copy(loading = false, plan = r.value) }
                    viewModelScope.launch { askWeather() }
                    readLetter()
                }
                is Outcome.Failure -> _state.update { it.copy(loading = false, message = UiText.Plain(r.error.userMessage())) }
            }
        }
    }

    private suspend fun readLetter() {
        val r = letters?.letter(id) ?: return
        if (r is Outcome.Success) _state.update { it.copy(letter = LetterState(known = true, letter = r.value)) }
    }

    /** Sends the letter to be kept closed; [then] once it is. */
    fun writeLetter(text: String, then: () -> Unit) {
        if (letters == null || _state.value.letter.busy) return
        _state.update { it.copy(letter = it.letter.copy(busy = true, error = null)) }
        viewModelScope.launch {
            when (val r = letters.writeLetter(id, text)) {
                is Outcome.Success -> {
                    _state.update { it.copy(letter = LetterState(known = true, letter = r.value)) }
                    then()
                }
                is Outcome.Failure -> _state.update { it.copy(letter = it.letter.copy(busy = false, error = UiText.Plain(r.error.userMessage()))) }
            }
        }
    }

    private suspend fun askWeather() {
        val s = _state.value
        val race = s.plan?.summary?.raceDate ?: return
        val place = sky.place ?: return
        if (s.today.daysUntil(race) !in 0..Race.FORECAST_DAYS) return
        val day = weather.day(place, race) ?: return
        _state.update { it.copy(weather = day) }
    }
}
