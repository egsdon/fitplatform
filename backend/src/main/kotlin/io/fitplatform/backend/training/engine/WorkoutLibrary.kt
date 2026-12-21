package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText

/**
 * The sessions plans are built from. With [paces], easy running, tempo and intervals aim at the athlete's own paces;
 * without them at heart-rate zones 2, 4 and 5. Race pace only appears when there is a goal pace. Every session is
 * timed, so its duration is always known.
 */
internal class WorkoutLibrary(private val paces: Paces?, private val goalPaceSecondsPerKm: Int?) {
    private val easyTarget: StepTarget = paces?.let { StepTarget.Pace(it.easy, EASY_TOLERANCE) } ?: StepTarget.HeartRateZone(2)
    private val thresholdTarget: StepTarget = paces?.let { StepTarget.Pace(it.tempo, PACE_TOLERANCE) } ?: StepTarget.HeartRateZone(4)
    private val intervalTarget: StepTarget = paces?.let { StepTarget.Pace(it.interval, PACE_TOLERANCE) } ?: StepTarget.HeartRateZone(5)

    /** Strides need a pace: at heart rate they would be over before the heart rate rose. */
    val hasStrides: Boolean get() = paces != null

    fun easy(seconds: Int, strides: Boolean = false): WorkoutDefinition {
        if (!strides || !hasStrides || seconds < MIN_EASY_WITH_STRIDES) return run("Easy run", WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds), easyTarget))
        return run(
            "Easy run + strides",
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds - STRIDES_SECONDS), easyTarget),
            WorkoutStep.Repeat(
                STRIDES,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(STRIDE_SECONDS), StepTarget.Pace(paces!!.interval, 10), notes = "Quick and relaxed, not a sprint"),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(STRIDE_RECOVERY_SECONDS), notes = "Walk or jog"),
                ),
            ),
        )
    }

    /** [racePaceSeconds] at the end at goal pace, when there is one. */
    fun long(seconds: Int, racePaceSeconds: Int = 0): WorkoutDefinition {
        val pace = goalPaceSecondsPerKm
        if (racePaceSeconds <= 0 || pace == null) return run("Long run", WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds), easyTarget))
        return run(
            "Long run, last ${WorkoutText.time(racePaceSeconds)} at race pace",
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds - racePaceSeconds), easyTarget),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(racePaceSeconds), StepTarget.Pace(pace, PACE_TOLERANCE)),
        )
    }

    /** Continuous up to 20 minutes of work, else repeats of up to 10 minutes with 2 minutes of easy jogging between. */
    fun threshold(workSeconds: Int): WorkoutDefinition {
        if (workSeconds <= CONTINUOUS_TEMPO_MAX) {
            return session("Tempo ${WorkoutText.time(workSeconds)}", WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(workSeconds), thresholdTarget))
        }
        val reps = (workSeconds + THRESHOLD_REP_MAX - 1) / THRESHOLD_REP_MAX
        val rep = workSeconds / reps / 60 * 60
        return session(
            "Threshold $reps × ${WorkoutText.time(rep)}",
            WorkoutStep.Repeat(
                reps,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(rep), thresholdTarget),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(THRESHOLD_RECOVERY)),
                ),
            ),
        )
    }

    fun intervals(reps: Int): WorkoutDefinition = session(
        "Intervals $reps × ${WorkoutText.time(INTERVAL_SECONDS)}",
        WorkoutStep.Repeat(
            reps,
            listOf(
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(INTERVAL_SECONDS), intervalTarget),
                WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(INTERVAL_RECOVERY), notes = "Easy jog"),
            ),
        ),
    )

    fun race(goal: PlanGoal): WorkoutDefinition {
        val meters = requireNotNull(goal.raceMeters) { "$goal is not a race" }
        val target: StepTarget = goalPaceSecondsPerKm?.let { StepTarget.Pace(it, 0) } ?: StepTarget.Open
        val race = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(meters), target, notes = "Race")
        val name = when (goal) {
            PlanGoal.FIVE_K -> "5K race"
            PlanGoal.TEN_K -> "10K race"
            PlanGoal.HALF_MARATHON -> "Half marathon"
            PlanGoal.MARATHON -> "Marathon"
            PlanGoal.GENERAL_FITNESS -> error("not a race")
        }
        // Short races start after a warm-up; for the longer ones the first kilometres are the warm-up.
        return if (meters <= 10_000) run(name, WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(RACE_WARMUP), easyTarget), race) else run(name, race)
    }

    private fun session(name: String, main: WorkoutStep) = run(
        name,
        WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(WARMUP), easyTarget),
        main,
        WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(COOLDOWN)),
    )

    private fun run(name: String, vararg steps: WorkoutStep) = WorkoutDefinition(sport = Sport.RUNNING, name = name, steps = steps.toList())

    companion object {
        const val PACE_TOLERANCE = 5

        /** Easy running has more room either way than hard work. */
        const val EASY_TOLERANCE = 15
        const val WARMUP = 15 * 60
        const val COOLDOWN = 10 * 60
        const val RACE_WARMUP = 10 * 60
        const val CONTINUOUS_TEMPO_MAX = 20 * 60
        const val THRESHOLD_REP_MAX = 10 * 60
        const val THRESHOLD_RECOVERY = 2 * 60
        const val INTERVAL_SECONDS = 3 * 60
        const val INTERVAL_RECOVERY = 2 * 60
        const val STRIDES = 6
        const val STRIDE_SECONDS = 20
        const val STRIDE_RECOVERY_SECONDS = 60
        const val STRIDES_SECONDS = STRIDES * (STRIDE_SECONDS + STRIDE_RECOVERY_SECONDS)
        const val MIN_EASY_WITH_STRIDES = 28 * 60
    }
}
