package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A structured workout in the platform's own format, independent of any watch or service: what the plan
 * generator writes, the calendar stores (as JSON), the app shows and, later, the Garmin converter translates.
 * Units are SI plus bpm, as everywhere in storage. See docs/03-api-contracts.md §3.6 for the JSON.
 *
 * [WorkoutValidation] decides what is allowed; the model itself accepts anything so that a bad document can be
 * read and reported field by field instead of failing to parse.
 */
@Serializable
data class WorkoutDefinition(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val sport: Sport,
    val name: String,
    val description: String? = null,
    val steps: List<WorkoutStep>,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/** One step, or a block of steps repeated [Repeat.count] times. Repeats may nest (up to a limit). */
@Serializable
sealed interface WorkoutStep {

    @Serializable
    @SerialName("STEP")
    data class Single(
        val intent: StepIntent,
        val duration: StepDuration,
        val target: StepTarget = StepTarget.Open,
        /** Shown with the step, e.g. "Relaxed, tall posture". */
        val notes: String? = null,
    ) : WorkoutStep

    @Serializable
    @SerialName("REPEAT")
    data class Repeat(val count: Int, val steps: List<WorkoutStep>) : WorkoutStep

    companion object {
        /** The note of a step to walk: apps then say "Walk" for it, whatever its intent. */
        const val WALK = "Walk"
    }
}

@Serializable
enum class StepIntent { WARMUP, ACTIVE, RECOVERY, REST, COOLDOWN, OTHER }

/** When a step ends. */
@Serializable
sealed interface StepDuration {

    @Serializable
    @SerialName("TIME")
    data class Time(val seconds: Int) : StepDuration

    @Serializable
    @SerialName("DISTANCE")
    data class Distance(val meters: Int) : StepDuration

    /** Ends when the athlete presses Lap. */
    @Serializable
    @SerialName("LAP_BUTTON")
    data object LapButton : StepDuration

    /** Ends once heart rate falls below [bpm], e.g. recovery between hill repeats. */
    @Serializable
    @SerialName("HR_BELOW")
    data class HeartRateBelow(val bpm: Int) : StepDuration

    @Serializable
    @SerialName("HR_ABOVE")
    data class HeartRateAbove(val bpm: Int) : StepDuration

    /** Strength sets. */
    @Serializable
    @SerialName("REPS")
    data class Reps(val count: Int) : StepDuration
}

/** What the athlete aims for during a step. Ranges include both ends. */
@Serializable
sealed interface StepTarget {

    @Serializable
    @SerialName("OPEN")
    data object Open : StepTarget

    /** [secondsPerKm] ± [toleranceSeconds]: 260 ± 5 is 4:15 to 4:25 per km. */
    @Serializable
    @SerialName("PACE")
    data class Pace(val secondsPerKm: Int, val toleranceSeconds: Int = 0) : StepTarget {
        val fastestSecondsPerKm: Int get() = secondsPerKm - toleranceSeconds
        val slowestSecondsPerKm: Int get() = secondsPerKm + toleranceSeconds
    }

    @Serializable
    @SerialName("SPEED")
    data class Speed(val minMps: Double, val maxMps: Double) : StepTarget

    @Serializable
    @SerialName("HEART_RATE")
    data class HeartRate(val minBpm: Int, val maxBpm: Int) : StepTarget

    /**
     * Zones 1 to 5 are 50-60, 60-70, 70-80, 80-90 and 90-100 % of max heart rate: the same zones as the
     * Edwards training load calculated for activities, so planned and actual load compare.
     */
    @Serializable
    @SerialName("HEART_RATE_ZONE")
    data class HeartRateZone(val zone: Int) : StepTarget

    /** Steps per minute (running, walking), revolutions per minute (cycling), strokes per minute (swimming). */
    @Serializable
    @SerialName("CADENCE")
    data class Cadence(val min: Int, val max: Int) : StepTarget

    @Serializable
    @SerialName("POWER")
    data class Power(val minWatts: Int, val maxWatts: Int) : StepTarget
}

/**
 * Every [WorkoutStep.Single] in order, with repeats expanded: what the athlete actually does. Call it on a
 * validated definition, which keeps the expansion to [WorkoutValidation.MAX_EXPANDED_STEPS] steps.
 */
fun WorkoutDefinition.expandedSteps(): List<WorkoutStep.Single> = buildList {
    fun add(steps: List<WorkoutStep>) {
        for (step in steps) {
            when (step) {
                is WorkoutStep.Single -> add(step)
                is WorkoutStep.Repeat -> repeat(step.count.coerceAtLeast(0)) { add(step.steps) }
            }
        }
    }
    add(steps)
}
