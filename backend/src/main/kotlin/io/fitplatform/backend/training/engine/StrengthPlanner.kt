package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/** What running a day asks for, from least to most. */
enum class RunLoad { NONE, EASY, HARD, LONG, RACE }

data class StrengthDay(val date: LocalDate, val workout: WorkoutDefinition)

/**
 * Where strength goes in a running plan, and what is done.
 *
 * As often as asked while the running builds, then once a week, which keeps what was gained; none in the last week
 * before a race. Never on a rest day, at least [APART] days apart, and away from the day before a hard session or long
 * run where the week allows it. One day of the week always stays free.
 */
object StrengthPlanner {
    /** Times a week that can be chosen. */
    val PER_WEEK = 0..2
    const val APART = 2

    /** Days before a race without any. */
    const val BEFORE_RACE = 7

    /**
     * The sessions from [from] on. [runs] are the plan's runs by day; [weeks] its Mondays with their phases; [kept] are
     * strength days that stay as they are, which count for their week.
     */
    fun plan(
        weeks: List<Pair<LocalDate, WeekPhase>>,
        runs: Map<LocalDate, RunLoad>,
        restDays: Set<Int>,
        perWeek: Int,
        from: LocalDate,
        last: LocalDate,
        raceDate: LocalDate?,
        kept: List<LocalDate> = emptyList(),
    ): List<StrengthDay> {
        val placed = kept.sorted().toMutableList()
        val made = mutableListOf<StrengthDay>()
        for ((monday, phase) in weeks.sortedBy { it.first }) {
            val week = (0..6).map { monday.plus(it, DateTimeUnit.DAY) }
            val need = perWeek.coerceAtMost(most(phase)) - placed.count { it in week }
            if (need <= 0) continue
            val days = week.filter { d ->
                d >= from && d <= last && d.dayOfWeek.isoDayNumber !in restDays && runs[d] != RunLoad.RACE &&
                    (raceDate == null || d.daysUntil(raceDate) > BEFORE_RACE) && placed.none { it.daysUntil(d) in -(APART - 1)..<APART }
            }
            val busy = week.filter { d -> (runs[d] ?: RunLoad.NONE) != RunLoad.NONE || d in placed }.toSet()
            for (d in pick(days, need, busy, runs)) {
                placed += d
                made += StrengthDay(d, session(made.size, phase))
            }
        }
        return made
    }

    private fun most(phase: WeekPhase): Int = when (phase) {
        WeekPhase.BASE, WeekPhase.BUILD -> 2
        WeekPhase.PEAK, WeekPhase.TAPER, WeekPhase.RECOVERY -> 1
        WeekPhase.RACE -> 0
    }

    /** The [need] days that get in the way of running least; fewer when the week has no room. */
    private fun pick(days: List<LocalDate>, need: Int, busy: Set<LocalDate>, runs: Map<LocalDate, RunLoad>): List<LocalDate> {
        fun free(chosen: List<LocalDate>) = (busy + chosen).size < 7
        if (need >= 2) {
            days.flatMapIndexed { i, a -> days.drop(i + 1).filter { a.daysUntil(it) >= APART }.map { listOf(a, it) } }
                .filter(::free).minByOrNull { pair -> pair.sumOf { cost(it, runs) } }?.let { return it }
        }
        return days.map { listOf(it) }.filter(::free).minByOrNull { cost(it.single(), runs) }.orEmpty()
    }

    private fun cost(day: LocalDate, runs: Map<LocalDate, RunLoad>): Int {
        val here = when (runs[day] ?: RunLoad.NONE) {
            RunLoad.NONE -> 0
            RunLoad.EASY -> 1
            RunLoad.HARD -> 2
            RunLoad.LONG, RunLoad.RACE -> 5
        }
        val next = runs[day.plus(1, DateTimeUnit.DAY)] ?: RunLoad.NONE
        return here + if (next >= RunLoad.HARD) 3 else 0
    }

    /** Two sessions in turn. Fewer and heavier repetitions as the running gets harder, and less of it when that eases. */
    private fun session(index: Int, phase: WeekPhase): WorkoutDefinition {
        val (sets, reps) = when (phase) {
            WeekPhase.BASE -> 3 to 10
            WeekPhase.BUILD -> 3 to 6
            WeekPhase.PEAK -> 3 to 5
            WeekPhase.RECOVERY -> 2 to 8
            WeekPhase.TAPER, WeekPhase.RACE -> 2 to 5
        }
        val warmUp = WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(300), notes = "Move, no weights")
        val steps = if (index % 2 == 0) {
            listOf(
                sets(sets, reps, "Squats", 120), sets(sets, reps, "Romanian deadlifts", 120),
                sets(sets, 12, "Calf raises", 60), hold(2, 45, "Plank"),
            )
        } else {
            listOf(
                sets(2, 15, "Pogo jumps", 60), sets(sets, reps, "Split squats, each leg", 120),
                sets(sets, reps, "Hip thrusts", 120), hold(2, 60, "Side plank, change sides halfway"),
            )
        }
        return WorkoutDefinition(
            sport = Sport.STRENGTH, name = if (index % 2 == 0) "Strength: squats" else "Strength: lunges",
            description = "Pick a weight you could lift two more times. Run first if there is a run that day.",
            steps = listOf(warmUp) + steps,
        )
    }

    private fun sets(count: Int, reps: Int, what: String, rest: Int) =
        WorkoutStep.Repeat(count, listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Reps(reps), notes = what), rest(rest)))

    private fun hold(count: Int, seconds: Int, what: String) =
        WorkoutStep.Repeat(count, listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds), notes = what), rest(60)))

    private fun rest(seconds: Int) = WorkoutStep.Single(StepIntent.REST, StepDuration.Time(seconds))
}
