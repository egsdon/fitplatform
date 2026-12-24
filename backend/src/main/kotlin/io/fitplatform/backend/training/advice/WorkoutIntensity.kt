package io.fitplatform.backend.training.advice

import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlin.math.roundToInt

/**
 * Whether a workout is a hard session, from what it asks for: at least [HARD_MIN_SECONDS] of work at threshold or
 * faster. Strides and a short pick-up stay easy. When the athlete's numbers needed to tell (max heart rate, threshold
 * pace) are missing, or a hard step's length can't be known, it counts as hard: the rules then err on the side of rest.
 */
object WorkoutIntensity {
    const val HARD_MIN_SECONDS = 5 * 60
    const val HARD_ZONE = 4
    const val HARD_HR_SHARE = 0.80

    /** A pace up to this much slower than threshold pace still counts as threshold work. */
    const val THRESHOLD_MARGIN_SECONDS = 15

    fun isHard(definition: WorkoutDefinition, maxHr: Int?, thresholdPaceSecondsPerKm: Int?): Boolean =
        hardSeconds(definition.steps, maxHr, thresholdPaceSecondsPerKm) >= HARD_MIN_SECONDS

    private fun hardSeconds(steps: List<WorkoutStep>, maxHr: Int?, threshold: Int?): Int = steps.sumOf { step ->
        when (step) {
            is WorkoutStep.Repeat -> step.count * hardSeconds(step.steps, maxHr, threshold)
            is WorkoutStep.Single ->
                if (step.intent != StepIntent.ACTIVE || !hard(step.target, maxHr, threshold)) 0 else length(step) ?: HARD_MIN_SECONDS
        }
    }

    private fun hard(target: StepTarget, maxHr: Int?, threshold: Int?): Boolean = when (target) {
        is StepTarget.Open, is StepTarget.Cadence -> false
        is StepTarget.HeartRateZone -> target.zone >= HARD_ZONE
        is StepTarget.HeartRate -> maxHr == null || target.minBpm >= HARD_HR_SHARE * maxHr
        is StepTarget.Pace -> threshold == null || target.secondsPerKm <= threshold + THRESHOLD_MARGIN_SECONDS
        is StepTarget.Speed -> threshold == null || target.maxMps <= 0.0 || 1000 / target.maxMps <= threshold + THRESHOLD_MARGIN_SECONDS
        is StepTarget.Power -> true
    }

    /** Seconds, when the step says or its pace makes it known. */
    private fun length(step: WorkoutStep.Single): Int? = when (val d = step.duration) {
        is StepDuration.Time -> d.seconds
        is StepDuration.Distance -> when (val t = step.target) {
            is StepTarget.Pace -> (d.meters / 1000.0 * t.secondsPerKm).roundToInt()
            is StepTarget.Speed -> if (t.maxMps > 0) (d.meters / t.maxMps).roundToInt() else null
            else -> null
        }
        else -> null
    }
}
