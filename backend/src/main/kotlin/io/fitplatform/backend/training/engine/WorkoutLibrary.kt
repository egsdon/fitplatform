package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The sessions plans are built from. With [paces], easy running, tempo and intervals aim at the athlete's own paces;
 * without them at heart-rate zones 2, 4 and 5. Race pace only appears when there is a goal pace. Every session is
 * timed, so its duration is always known.
 */
internal class WorkoutLibrary(private val paces: Paces?, private val goalPaceSecondsPerKm: Int?, private val strides: Boolean = true) {
    private val easyTarget: StepTarget = paces?.let { StepTarget.Pace(it.easy, EASY_TOLERANCE) } ?: StepTarget.HeartRateZone(2)
    private val thresholdTarget: StepTarget = paces?.let { StepTarget.Pace(it.tempo, PACE_TOLERANCE) } ?: StepTarget.HeartRateZone(4)
    private val intervalTarget: StepTarget = paces?.let { StepTarget.Pace(it.interval, PACE_TOLERANCE) } ?: StepTarget.HeartRateZone(5)

    /** Strides need a pace: at heart rate they would be over before the heart rate rose. */
    val hasStrides: Boolean get() = strides && paces != null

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

    /** Four minutes of easy running and one of walking, in turns: the first weeks after a long break. */
    fun runWalk(seconds: Int): WorkoutDefinition {
        val turns = seconds / (RUN_PIECE + WALK_PIECE)
        return run(
            "Walk and run $turns × ${WorkoutText.time(RUN_PIECE)}",
            WorkoutStep.Repeat(
                turns,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(RUN_PIECE), easyTarget),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(WALK_PIECE), notes = WorkoutStep.WALK),
                ),
            ),
        )
    }

    /** [finishSeconds] at the end at the race's pace, or its effort when no time is aimed for. */
    fun long(seconds: Int, goal: PlanGoal, finishSeconds: Int = 0): WorkoutDefinition {
        if (finishSeconds <= 0) return run("Long run", WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds), easyTarget))
        return run(
            "Long run, last ${WorkoutText.time(finishSeconds)} at ${raceWords(goal)}",
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds - finishSeconds), easyTarget),
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(finishSeconds), raceTarget(goal)),
        )
    }

    /** About as fast as could be held for an hour: in one piece at first, then in repeats that get longer with [progress] (0 to 1). */
    fun threshold(workSeconds: Int, progress: Double): WorkoutDefinition {
        if (workSeconds <= CONTINUOUS_TEMPO_MAX && progress < 0.5) {
            return session("Tempo ${WorkoutText.time(workSeconds)}", WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(workSeconds), thresholdTarget))
        }
        val longest = pick(THRESHOLD_REPS, progress)
        val reps = max(2, (workSeconds + longest - 1) / longest)
        val rep = workSeconds / reps / 60 * 60
        return repeats("Threshold $reps × ${WorkoutText.time(rep)}", reps, rep, thresholdTarget, THRESHOLD_RECOVERY)
    }

    /** Hard repeats of 2, 3, then 4 minutes: long enough to spend time near the highest oxygen uptake. */
    fun intervals(workSeconds: Int, progress: Double): WorkoutDefinition {
        val rep = pick(INTERVAL_REPS, progress)
        val reps = max(INTERVALS_MIN, workSeconds / rep)
        return repeats("Intervals $reps × ${WorkoutText.time(rep)}", reps, rep, intervalTarget, if (rep < 180) 90 else if (rep < 240) 120 else 180)
    }

    /** Short climbs for strength and stride, before the fast work on the flat. The range is wide, from easy to interval pace: the hill sets the speed. */
    fun hills(workSeconds: Int, progress: Double): WorkoutDefinition {
        val rep = pick(HILL_REPS, progress)
        val reps = (workSeconds / rep).coerceIn(SHORT_MIN, SHORT_MAX)
        val target = paces?.let { StepTarget.Pace((it.interval + it.easy) / 2, max(PACE_TOLERANCE, (it.easy - it.interval) / 2)) } ?: StepTarget.HeartRateZone(4)
        return repeats("Hills $reps × ${WorkoutText.time(rep)}", reps, rep, target, rep * 2, "Uphill, strong and upright. No hill: run it quick on the flat", "Jog back down")
    }

    /**
     * Short and quicker than intervals, with a long rest: for speed and an easy stride, not to get tired. Without
     * paces it goes by feel, as the heart rate comes too late to say anything.
     */
    fun fast(workSeconds: Int, progress: Double): WorkoutDefinition {
        val rep = pick(HILL_REPS, progress)
        val reps = (workSeconds / rep).coerceIn(SHORT_MIN, SHORT_MAX)
        val target = paces?.let { StepTarget.Pace(fastPace(it), FAST_TOLERANCE) } ?: StepTarget.Open
        return repeats("Fast repeats $reps × ${WorkoutText.time(rep)}", reps, rep, target, rep * 2, "Quick and relaxed, not a sprint", "Walk or jog")
    }

    /** Repeats at the race's own pace, longer as the race comes nearer. */
    fun racePace(goal: PlanGoal, workSeconds: Int, progress: Double): WorkoutDefinition {
        val rep = pick(raceReps(goal), progress)
        val reps = max(if (goal == PlanGoal.FIVE_K) INTERVALS_MIN else 2, workSeconds / rep)
        return repeats("$reps × ${WorkoutText.time(rep)} at ${raceWords(goal)}", reps, rep, raceTarget(goal), RACE_PACE_RECOVERY)
    }

    /** A few days before the race: short and at its pace, to stay sharp without getting tired. */
    fun opener(goal: PlanGoal): WorkoutDefinition {
        val short = goal == PlanGoal.FIVE_K || goal == PlanGoal.TEN_K
        val (reps, rep, rest) = if (short) Triple(6, 60, 60) else Triple(3, 180, 120)
        return repeats("Sharpen $reps × ${WorkoutText.time(rep)}", reps, rep, raceTarget(goal), rest, warmup = OPENER_WARMUP, cooldown = OPENER_COOLDOWN)
    }

    /** The goal pace; without a target time, where that race sits between the chosen paces, or its heart-rate zone. */
    private fun raceTarget(goal: PlanGoal): StepTarget {
        goalPaceSecondsPerKm?.let { return StepTarget.Pace(it, PACE_TOLERANCE) }
        val p = paces ?: return StepTarget.HeartRateZone(if (goal == PlanGoal.MARATHON) 3 else if (goal == PlanGoal.FIVE_K) 5 else 4)
        return StepTarget.Pace(
            when (goal) {
                PlanGoal.FIVE_K -> p.interval
                PlanGoal.TEN_K -> (p.interval + p.tempo) / 2
                PlanGoal.MARATHON -> p.tempo + (p.easy - p.tempo) / 3
                else -> p.tempo + (p.easy - p.tempo) / 10
            },
            PACE_TOLERANCE,
        )
    }

    private fun raceWords(goal: PlanGoal) = if (goalPaceSecondsPerKm != null) {
        "race pace"
    } else {
        when (goal) {
            PlanGoal.FIVE_K -> "5K effort"
            PlanGoal.TEN_K -> "10K effort"
            PlanGoal.HALF_MARATHON -> "half marathon effort"
            else -> "marathon effort"
        }
    }

    fun race(goal: PlanGoal): WorkoutDefinition {
        val meters = requireNotNull(goal.raceMeters) { "$goal is not a race" }
        val target: StepTarget = goalPaceSecondsPerKm?.let { StepTarget.Pace(it, 0) } ?: StepTarget.Open
        val race = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(meters), target, notes = "Race")
        val name = when (goal) {
            PlanGoal.FIVE_K -> "5K race"
            PlanGoal.TEN_K -> "10K race"
            PlanGoal.HALF_MARATHON -> "Half marathon"
            PlanGoal.MARATHON -> "Marathon"
            PlanGoal.GENERAL_FITNESS, PlanGoal.FIRST_FIVE_K -> error("not a race")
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

    private fun repeats(
        name: String, reps: Int, seconds: Int, target: StepTarget, recovery: Int, notes: String? = null, recoveryNotes: String = "Easy jog",
        warmup: Int = WARMUP, cooldown: Int = COOLDOWN,
    ) = run(
        name,
        WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(warmup), easyTarget),
        WorkoutStep.Repeat(
            reps,
            listOf(
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds), target, notes = notes),
                WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(recovery), notes = recoveryNotes),
            ),
        ),
        WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(cooldown)),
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
        const val THRESHOLD_RECOVERY = 2 * 60
        const val RACE_PACE_RECOVERY = 2 * 60
        const val INTERVALS_MIN = 3

        /** How many hills or fast repeats. */
        const val SHORT_MIN = 6
        const val SHORT_MAX = 10
        const val FAST_TOLERANCE = 10
        const val RUN_PIECE = 4 * 60
        const val WALK_PIECE = 60

        /** A little quicker than interval pace. */
        fun fastPace(paces: Paces): Int = (paces.interval - 10).coerceAtLeast(Paces.RANGE.first)
        const val OPENER_WARMUP = 10 * 60
        const val OPENER_COOLDOWN = 5 * 60

        /** How long each repeat is, in seconds, from a phase's first week to its last. */
        val THRESHOLD_REPS = listOf(8 * 60, 10 * 60, 15 * 60)
        val INTERVAL_REPS = listOf(120, 180, 240)
        val HILL_REPS = listOf(45, 60, 90)

        fun raceReps(goal: PlanGoal): List<Int> = when (goal) {
            PlanGoal.FIVE_K -> listOf(180, 240, 300)
            PlanGoal.TEN_K -> listOf(300, 360, 480)
            PlanGoal.HALF_MARATHON -> listOf(600, 720, 900)
            else -> listOf(900, 1200, 1200)
        }

        private fun pick(lengths: List<Int>, progress: Double): Int = lengths[(progress.coerceIn(0.0, 1.0) * lengths.lastIndex).roundToInt()]
        const val STRIDES = 6
        const val STRIDE_SECONDS = 20
        const val STRIDE_RECOVERY_SECONDS = 60
        const val STRIDES_SECONDS = STRIDES * (STRIDE_SECONDS + STRIDE_RECOVERY_SECONDS)
        const val MIN_EASY_WITH_STRIDES = 28 * 60
    }
}
