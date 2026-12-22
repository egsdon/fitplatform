package io.fitplatform.backend.training.advice

import io.fitplatform.backend.coach.proposal.WorkoutIntensity
import io.fitplatform.backend.training.engine.Paces
import io.fitplatform.backend.training.engine.WorkoutLibrary
import io.fitplatform.backend.training.monday
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.math.abs
import kotlin.math.roundToInt

/** What would change about one workout. */
sealed interface PlanChange {
    val workout: ScheduledWorkoutDto

    data class Move(override val workout: ScheduledWorkoutDto, val to: LocalDate) : PlanChange

    /** An easy run in its place, on the same day. */
    data class Ease(override val workout: ScheduledWorkoutDto, val definition: WorkoutDefinition) : PlanChange
    data class Skip(override val workout: ScheduledWorkoutDto) : PlanChange
}

/** Last night as measured; null where nothing was. */
data class Night(val sleepSeconds: Int?, val sleepScore: Int?, val hrv: Int?, val hrvLow: Int?) {
    val lowHrv: Boolean get() = hrv != null && hrvLow != null && hrv < hrvLow
    private val shortSleep: Boolean
        get() = sleepSeconds != null && (sleepSeconds < VERY_SHORT || sleepSeconds < SHORT && sleepScore != null && sleepScore < POOR_SCORE)

    val rough: Boolean get() = lowHrv || shortSleep

    companion object {
        const val VERY_SHORT = 5 * 3600
        const val SHORT = 6 * 3600

        /** Below this Garmin itself calls the night poor. */
        const val POOR_SCORE = 60
    }
}

/** A completed hard session at the plan's own paces: how far off them it was, and its heart rate. */
data class PaceSession(
    val on: LocalDate,
    /** Seconds per km; negative is faster than asked. */
    val offBy: Double,
    /** Whether every fast part's heart rate is known and no higher than such running normally asks for. */
    val calm: Boolean,
)

/** The plan and the days around today. */
class AdviceInput(
    val today: LocalDate,
    val planId: String,
    val planEnd: LocalDate,
    val inputs: PlanInputsDto,
    /** Everything on the calendar from two weeks back to three weeks ahead, with activities that may match. */
    val workouts: List<ScheduledWorkoutDto>,
    /** By Monday. */
    val phases: Map<LocalDate, TrainingPhase>,
    /** The night that ended today. */
    val night: Night?,
    val ranToday: Boolean,
    /** Oldest first. */
    val sessions: List<PaceSession>,
    /** What was answered before, by subject, and when. */
    val answered: Map<String, LocalDate>,
    val maxHr: Int?,
)

class Advice(val kind: AdviceKind, val subject: String, val changes: List<PlanChange> = emptyList(), val paces: Paces? = null)

/**
 * When the plan suggests changing itself, from fixed rules: one suggestion at a time, the most pressing first.
 *
 * - **Rough night:** a hard session or long run is planned today, and last night's HRV was below the runner's own usual
 *   range (as in trials of HRV-guided training, which run easy on such days), or the sleep was very short. The session
 *   trades places with an easy run of the next days; without one, today becomes an easy run.
 * - **Missed:** a hard session or long run of the last days wasn't done. It moves to a day with room, or takes an easy
 *   run's place; without room it is let go. A missed easy run isn't worth a word.
 * - **Paces:** the last three sessions at the plan's paces were all faster than asked at a normal heart rate, or all
 *   slower.
 *
 * Demanding days (hard, long or a race) never end up next to each other, no week gets more than [MAX_HARD] hard
 * sessions or loses its last rest day, and easier weeks stay easy. What wasn't measured suggests nothing.
 */
object PlanAdvisor {
    const val MAX_HARD = 2

    /** How many days ahead a session of today may go, and how long ago a missed one may be. */
    const val AHEAD = 4
    const val MISSED_DAYS = 3

    /** Days between two long runs, at least. */
    const val LONG_APART = 5

    /** Days before a race without anything moved to them. */
    const val BEFORE_RACE = 4
    const val EASY_MAX_SECONDS = 45 * 60
    const val EASY_MIN_SECONDS = 20 * 60

    const val PACE_SESSIONS = 3
    const val FASTER_BY = 6.0
    const val SLOWER_BY = 8.0

    private val EASING = setOf(TrainingPhase.RECOVERY, TrainingPhase.TAPER, TrainingPhase.RACE)

    fun easeSubject(day: LocalDate) = "EASE:$day"
    fun missedSubject(workoutId: String) = "MISSED:$workoutId"
    fun pacesSubject(planId: String) = "PACES:$planId"

    fun advise(input: AdviceInput): Advice? = roughNight(input) ?: missed(input) ?: paces(input)

    fun roughNight(i: AdviceInput): Advice? {
        val subject = easeSubject(i.today)
        if (i.night?.rough != true || i.ranToday || subject in i.answered) return null
        val hard = i.workouts.singleOrNull { it.planId == i.planId && it.scheduledOn == i.today && it.open && i.demanding(it) && !it.race } ?: return null
        val days = (1..AHEAD).map { i.today.plus(it, DateTimeUnit.DAY) }
        val swap = days.firstNotNullOfOrNull { day -> i.easyOn(day)?.takeIf { i.roomFor(hard, day, listOf(it)) } }
        val changes = if (swap != null) {
            listOf(PlanChange.Move(hard, swap.scheduledOn), PlanChange.Move(swap, i.today))
        } else {
            val seconds = (hard.estimate.durationSeconds ?: EASY_MAX_SECONDS).coerceAtMost(EASY_MAX_SECONDS)
            listOf(PlanChange.Ease(hard, easyRun(i.inputs, seconds)))
        }
        return Advice(AdviceKind.EASE_TODAY, subject, changes)
    }

    fun missed(i: AdviceInput): Advice? {
        val since = i.today.minus(MISSED_DAYS, DateTimeUnit.DAY)
        val w = i.workouts.filter {
            it.planId == i.planId && it.open && !it.race && it.scheduledOn >= since && it.scheduledOn < i.today && i.demanding(it) &&
                // A run that may have been it: that question comes first.
                it.suggestedActivityId == null && missedSubject(it.id) !in i.answered
        }.maxByOrNull { it.scheduledOn } ?: return null
        val first = if (i.ranToday || i.night?.rough == true) 1 else 0
        val days = (first..AHEAD).map { i.today.plus(it, DateTimeUnit.DAY) }
        val free = days.firstOrNull { day -> day.dayOfWeek.isoDayNumber !in i.inputs.restDays && i.on(day).isEmpty() && i.keepsRest(day) && i.roomFor(w, day) }
        if (free != null) return Advice(AdviceKind.MISSED_RUN, missedSubject(w.id), listOf(PlanChange.Move(w, free)))
        val instead = days.firstNotNullOfOrNull { day -> i.easyOn(day)?.takeIf { i.roomFor(w, day, listOf(it)) } }
        if (instead != null) {
            return Advice(AdviceKind.MISSED_RUN, missedSubject(w.id), listOf(PlanChange.Move(w, instead.scheduledOn), PlanChange.Skip(instead)))
        }
        return Advice(AdviceKind.DROP_MISSED, missedSubject(w.id), listOf(PlanChange.Skip(w)))
    }

    fun paces(i: AdviceInput): Advice? {
        val now = i.inputs.paces ?: return null
        val subject = pacesSubject(i.planId)
        val answered = i.answered[subject]
        val last = i.sessions.filter { answered == null || it.on > answered }.takeLast(PACE_SESSIONS)
        if (last.size < PACE_SESSIONS) return null
        val faster = last.all { it.offBy <= -FASTER_BY && it.calm }
        val slower = last.all { it.offBy >= SLOWER_BY }
        if (!faster && !slower) return null
        // Halfway to what was run, in steps of 5 s a km.
        val step = (abs(last.map { it.offBy }.average()) / 2 / 5).roundToInt().coerceIn(1, 2) * 5
        val by = if (faster) -step else step
        val new = Paces(now.easySecondsPerKm, now.tempoSecondsPerKm + by, now.intervalSecondsPerKm + by)
        if (new.interval !in Paces.RANGE || new.tempo >= new.easy) return null
        // Nothing left that they would change.
        if (i.workouts.none { it.planId == i.planId && it.open && it.scheduledOn >= i.today && !it.race }) return null
        return Advice(if (faster) AdviceKind.FASTER_PACES else AdviceKind.SLOWER_PACES, subject, paces = new)
    }

    /** How a completed session went against the plan's tempo and interval pace; null when nothing in it was run at them. */
    fun session(on: LocalDate, steps: List<StepComparisonDto>, inputs: PlanInputsDto, maxHr: Int?): PaceSession? {
        val paces = inputs.paces ?: return null
        var seconds = 0.0
        var off = 0.0
        var calm = maxHr != null
        for (s in steps) {
            val target = (s.target as? StepTarget.Pace)?.secondsPerKm ?: continue
            if (s.intent != StepIntent.ACTIVE || target != paces.tempoSecondsPerKm && target != paces.intervalSecondsPerKm) continue
            // Strides are over before pace or heart rate says anything.
            val actual = s.actual?.takeIf { it.durationSeconds >= 60 } ?: continue
            val speed = actual.avgSpeedMps?.takeIf { it > 0 } ?: continue
            seconds += actual.durationSeconds
            off += (1000 / speed - target) * actual.durationSeconds
            val limit = if (target == paces.intervalSecondsPerKm) 0.95 else 0.90
            val hr = actual.avgHr
            if (maxHr == null || hr == null || hr > limit * maxHr) calm = false
        }
        return if (seconds >= WorkoutIntensity.HARD_MIN_SECONDS) PaceSession(on, off / seconds, calm) else null
    }

    fun easyRun(inputs: PlanInputsDto, seconds: Int): WorkoutDefinition =
        WorkoutLibrary(pacesOf(inputs), null).easy((seconds / 300.0).roundToInt().times(300).coerceAtLeast(EASY_MIN_SECONDS))

    fun pacesOf(inputs: PlanInputsDto): Paces? = inputs.paces?.let { Paces(it.easySecondsPerKm, it.tempoSecondsPerKm, it.intervalSecondsPerKm) }
        ?: inputs.zonePacesSecondsPerKm.takeIf { inputs.paceMethod != RunningZonesDto.METHOD }.orEmpty().let { z -> Paces(z[2] ?: return null, z[4] ?: return null, z[5] ?: return null) }

    /** [definition] with the [old] paces replaced by the [new] ones, and those in between with them; the goal's race pace stays. */
    fun repaced(definition: WorkoutDefinition, old: Paces, new: Paces): WorkoutDefinition {
        if ("race pace" in definition.name) return definition
        val map = derived(new).let { to -> derived(old).mapIndexed { i, from -> from to to[i] }.asReversed().toMap() }
        fun step(s: WorkoutStep): WorkoutStep = when (s) {
            is WorkoutStep.Repeat -> s.copy(steps = s.steps.map(::step))
            is WorkoutStep.Single -> when (val t = s.target) {
                is StepTarget.Pace -> s.copy(target = t.copy(secondsPerKm = map[t.secondsPerKm] ?: t.secondsPerKm))
                else -> s
            }
        }
        return definition.copy(steps = definition.steps.map(::step))
    }

    /** The paces a plan's sessions use, the chosen ones first: see [WorkoutLibrary]. */
    private fun derived(p: Paces) = listOf(
        p.easy, p.tempo, p.interval, (p.interval + p.easy) / 2, (p.interval + p.tempo) / 2,
        p.tempo + (p.easy - p.tempo) / 3, p.tempo + (p.easy - p.tempo) / 10,
    )

    private val ScheduledWorkoutDto.open: Boolean get() = status == ScheduledWorkoutStatus.PLANNED
    private val ScheduledWorkoutDto.race: Boolean get() = kind == ScheduledWorkoutKind.RACE || role == WorkoutRole.RACE

    private fun AdviceInput.hard(w: ScheduledWorkoutDto): Boolean = w.role == WorkoutRole.THRESHOLD || w.role == WorkoutRole.INTERVALS ||
        w.role == null && !w.race && WorkoutIntensity.isHard(w.definition, maxHr, inputs.paces?.tempoSecondsPerKm)

    private fun AdviceInput.demanding(w: ScheduledWorkoutDto): Boolean = hard(w) || w.role == WorkoutRole.LONG || w.race

    private fun AdviceInput.on(day: LocalDate) = workouts.filter { it.scheduledOn == day && it.status != ScheduledWorkoutStatus.SKIPPED }

    /** The day's only workout, when it is one of the plan's easy runs still to do. */
    private fun AdviceInput.easyOn(day: LocalDate): ScheduledWorkoutDto? =
        on(day).singleOrNull()?.takeIf { it.planId == planId && it.open && it.role == WorkoutRole.EASY }

    /** What was or will be run: not skipped, not missed. */
    private fun AdviceInput.real() = workouts.filter { it.status == ScheduledWorkoutStatus.COMPLETED || it.open && it.scheduledOn >= today }

    /** Whether the week of [day] still has a day off with a run added on it. */
    private fun AdviceInput.keepsRest(day: LocalDate): Boolean {
        val week = monday(day)..monday(day).plus(6, DateTimeUnit.DAY)
        return (real().map { it.scheduledOn }.filter { it in week } + day).distinct().size < 7
    }

    /** Whether [w] fits on [day], the workouts in [gone] being off it. */
    private fun AdviceInput.roomFor(w: ScheduledWorkoutDto, day: LocalDate, gone: List<ScheduledWorkoutDto> = emptyList()): Boolean {
        if (day > planEnd) return false
        val others = real().filter { o -> o.id != w.id && gone.none { it.id == o.id } }
        val before = day.minus(1, DateTimeUnit.DAY)
        val after = day.plus(1, DateTimeUnit.DAY)
        if (others.any { demanding(it) && it.scheduledOn in before..after }) return false
        if (others.any { it.race && it.scheduledOn > day && it.scheduledOn <= day.plus(BEFORE_RACE, DateTimeUnit.DAY) }) return false
        val target = monday(day)
        if (target != monday(w.scheduledOn) && phases[target] in EASING) return false
        if (w.role == WorkoutRole.LONG) {
            val near = day.minus(LONG_APART - 1, DateTimeUnit.DAY)..day.plus(LONG_APART - 1, DateTimeUnit.DAY)
            return others.none { (it.role == WorkoutRole.LONG || it.race) && it.scheduledOn in near }
        }
        val week = target..target.plus(6, DateTimeUnit.DAY)
        return others.count { hard(it) && it.scheduledOn in week } < MAX_HARD
    }
}

/**
 * Days off, and the way back. A few days change nothing after them; from a week on, the first days are easy runs only,
 * and shorter: the longer the break, the longer that lasts. After being sick the first two days are always easy.
 */
object BreakPlanner {
    const val MAX_DAYS = 28

    class Result(val changes: List<PlanChange>, val easyUntil: LocalDate?)

    /** How many easier days follow [days] off. */
    fun easyDays(days: Int, sick: Boolean): Int = when {
        days < 7 -> if (sick) 2 else 0
        days <= 10 -> 2
        days <= 17 -> 10
        else -> 14
    }

    fun plan(from: LocalDate, days: Int, sick: Boolean, planId: String, planEnd: LocalDate, inputs: PlanInputsDto, workouts: List<ScheduledWorkoutDto>): Result {
        val to = from.plus(days - 1, DateTimeUnit.DAY)
        val open = workouts.filter { it.status == ScheduledWorkoutStatus.PLANNED }
        val skipped = open.filter { it.scheduledOn in from..to }.map { PlanChange.Skip(it) }
        val back = easyDays(days, sick)
        if (back == 0 || to >= planEnd) return Result(skipped, null)
        val until = to.plus(back, DateTimeUnit.DAY)
        val eased = open.filter { it.planId == planId && it.scheduledOn > to && it.scheduledOn <= until && it.role != WorkoutRole.RACE }.map { w ->
            if (w.definition.sport == Sport.STRENGTH) return@map PlanChange.Skip(w)
            // Half as long at first after a longer break, then three quarters.
            val share = if (back > 2 && w.scheduledOn <= to.plus(back / 2, DateTimeUnit.DAY)) 0.5 else 0.75
            PlanChange.Ease(w, PlanAdvisor.easyRun(inputs, ((w.estimate.durationSeconds ?: PlanAdvisor.EASY_MAX_SECONDS) * share).roundToInt()))
        }
        return Result(skipped + eased, if (eased.isEmpty()) null else minOf(until, planEnd))
    }
}
