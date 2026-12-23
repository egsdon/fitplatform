package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimator
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * From not running to 5 km: three times a week for nine weeks, running and walking in turns. The running pieces get
 * longer and the walks fewer until there are none, the way walk-run plans for beginners usually go. No pace and no
 * heart rate to hold: a beginner runs as slowly as they like. Its sessions follow each other from the first run day,
 * so starting in the middle of a week skips none.
 */
object FirstFiveK {
    const val RUNS_A_WEEK = 3

    /** [times] pieces of [run] seconds with [walk] seconds between them; one piece is a run without a walk. */
    private class Part(val times: Int, val run: Int, val walk: Int = 0)

    private val SESSIONS: List<Part> = listOf(
        Part(8, 60, 90), Part(8, 60, 90), Part(8, 60, 90),
        Part(6, 90, 120), Part(6, 90, 120), Part(7, 90, 120),
        Part(6, 120, 120), Part(6, 120, 120), Part(7, 120, 120),
        Part(5, 180, 120), Part(5, 180, 120), Part(6, 180, 120),
        Part(4, 300, 120), Part(4, 300, 120), Part(3, 420, 120),
        Part(3, 480, 120), Part(3, 480, 120), Part(2, 720, 120),
        Part(2, 720, 120), Part(2, 720, 120), Part(2, 840, 120),
        Part(1, 1200), Part(1, 1200), Part(1, 1500),
        Part(1, 1500), Part(1, 1680),
    )
    private const val WALK_IN = 300
    private const val WALK_OUT = 300
    private const val METERS = 5_000

    private fun walk(intent: StepIntent, seconds: Int) = WorkoutStep.Single(intent, StepDuration.Time(seconds), notes = WorkoutStep.WALK)
    private fun run(seconds: Int) = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds))
    private fun workout(name: String, middle: List<WorkoutStep>) =
        WorkoutDefinition(sport = Sport.RUNNING, name = name, steps = listOf(walk(StepIntent.WARMUP, WALK_IN)) + middle + walk(StepIntent.COOLDOWN, WALK_OUT))

    private fun workout(p: Part): WorkoutDefinition {
        if (p.times == 1) return workout("Run ${WorkoutText.time(p.run)}", listOf(run(p.run)))
        val turns = WorkoutStep.Repeat(p.times - 1, listOf(run(p.run), walk(StepIntent.RECOVERY, p.walk)))
        // No walk after the last piece: the walk home comes then anyway.
        return workout("Walk and run ${p.times} × ${WorkoutText.time(p.run)}", listOf(turns, run(p.run)))
    }

    private fun last() = workout("Your first 5K", listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(METERS))))

    fun generate(inputs: PlanInputs): GeneratedPlan {
        val days = (PlanGenerator.spread(DayOfWeek.entries.filter { it !in inputs.restDays }, listOf(inputs.longRunDay), RUNS_A_WEEK - 1) + inputs.longRunDay).toSet()
        val workouts = SESSIONS.map(::workout) + last()
        val runDays = generateSequence(inputs.startDate) { it.plus(1, DateTimeUnit.DAY) }.filter { it.dayOfWeek in days }.take(workouts.size).toList()
        val byDay = runDays.zip(workouts).toMap()
        val end = runDays.last()
        val monday = PlanGenerator.monday(inputs.startDate)
        val count = monday.daysUntil(end) / 7 + 1
        val context = EstimateContext(inputs.zonePaces, inputs.maxHr)
        val weeks = (0 until count).map { i ->
            val start = monday.plus(i * 7, DateTimeUnit.DAY)
            PlannedWeek(
                i, start, if (i < count / 2) WeekPhase.BASE else WeekPhase.BUILD,
                (0 until 7).map { start.plus(it, DateTimeUnit.DAY) }.filter { it >= inputs.startDate && it <= end }.map { date ->
                    val w = byDay[date]
                    if (w == null) PlannedDay(date, DayKind.REST)
                    else PlannedDay(date, DayKind.WORKOUT, if (date == end) SessionRole.LONG else SessionRole.EASY, w, WorkoutEstimator.estimate(w, context))
                },
            )
        }
        val first = weeks.first().trainingSeconds
        return GeneratedPlan(inputs.goal, inputs.startDate, end, first, null, weeks, emptyList())
    }
}
