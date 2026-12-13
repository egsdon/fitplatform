package io.fitplatform.contracts.api.plan

import io.fitplatform.contracts.api.IsoInstantSerializer
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** How a workout got the activity that completed it. */
@Serializable
enum class MatchMethod {
    /**
     * Matched when the activity was imported: same sport, the same local day, and either close to the planned
     * time and distance or one lap per planned step.
     */
    AUTOMATIC,

    /** You picked the activity. */
    MANUAL,
}

/** An activity of yours, for matching a workout or declining a suggestion. */
@Serializable
data class MatchActivityRequest(val activityId: String)

/** How the planned steps were lined up with the recording. */
@Serializable
enum class StepAlignment {
    /** A one-step workout: the whole recording is the step. */
    WHOLE,

    /** One lap per step: the watch ran the workout, or a lap was pressed at each step. */
    LAPS,

    /** Each step cut from the recording by its planned time or distance, in order. */
    DURATIONS,

    /**
     * Not lined up: a step ends on the lap button, a heart rate or reps, and the laps are not one per step. Only
     * the whole activity is compared.
     */
    NONE,
}

@Serializable
enum class ComparisonNote {
    /** The recording has a lap after the last step (running on after the workout); it is not compared. */
    EXTRA_LAP,

    /** The recording ends before the last step does. */
    ENDED_EARLY,

    /** Some steps are distances, but the recording has no distance: the steps could not be lined up. */
    NO_DISTANCE,

    /** The recording has no samples: steps could not be lined up, and time on target cannot be worked out. */
    NO_SAMPLES,
}

@Serializable
enum class TargetMetric { SPEED, HEART_RATE, CADENCE, POWER }

/**
 * A step's target as a range of one metric, both ends included; a null end has no limit. A pace is a speed range
 * in m/s; a pace without tolerance counts ± 5 s/km, about what GPS pace holds. A heart-rate zone is calculated
 * from the profile's max heart rate (zone 5: 90 % and up). Cadence is steps per minute when running.
 */
@Serializable
data class TargetRangeDto(val metric: TargetMetric, val min: Double? = null, val max: Double? = null)

/** Why a step with a target has no time on target. */
@Serializable
enum class TargetCheckGap {
    /** A heart-rate zone needs max heart rate in your profile. */
    NO_MAX_HR,

    /** The target's metric was recorded for less than half of the step. */
    TOO_FEW_READINGS,
}

/**
 * What was done in a step, as measured: the watch's lap values when steps are laps, otherwise from the recorded
 * samples. Speed is distance over timer time.
 */
@Serializable
data class StepActualDto(
    /** Where the step starts, in seconds from the start of the recording (pauses included). */
    val startOffsetSeconds: Double,
    /** Timer time: pauses left out. */
    val durationSeconds: Double,
    val distanceMeters: Double? = null,
    val avgSpeedMps: Double? = null,
    val avgHr: Int? = null,
    val avgCadence: Double? = null,
    val avgPower: Int? = null,
)

/** One planned step, in the order steps are done (repeats expanded), against what was done. */
@Serializable
data class StepComparisonDto(
    /** From 0, in the order steps are done. */
    val index: Int,
    /** The step's place in the definition's top-level `steps`: a single step or the repeat it belongs to. */
    val stepIndex: Int,
    /** Which time through that repeat, from 1. Null for a step outside repeats. */
    val iteration: Int? = null,
    val intent: StepIntent,
    val duration: StepDuration,
    val target: StepTarget,
    /** The target as a range; null for an open target, or a heart-rate zone without max heart rate. */
    val targetRange: TargetRangeDto? = null,
    /** Null when the recording ended before this step. */
    val actual: StepActualDto? = null,
    /** Share of the step's recorded time with the target metric in range, 0 to 100. Calculated from samples. */
    val inTargetPercent: Int? = null,
    /** Why there is no [inTargetPercent] for a step that has a target. */
    val inTargetGap: TargetCheckGap? = null,
    /** Done: at least 90 % of a planned time or distance, or its lap for a step that ends otherwise. */
    val completed: Boolean,
)

/** How many times through a top-level repeat were done, every step of it. */
@Serializable
data class RepeatResultDto(val stepIndex: Int, val planned: Int, val completed: Int)

/** A completed workout at a glance. */
@Serializable
data class ComplianceSummaryDto(
    val alignment: StepAlignment,
    val stepsPlanned: Int,
    /** Null when the steps could not be lined up. */
    val stepsCompleted: Int? = null,
    /** Over the steps that have a time on target, weighted by their recorded time. */
    val inTargetPercent: Int? = null,
    /** The whole activity's timer time, as measured (elapsed time when the file has no timer time). */
    val durationSeconds: Double? = null,
    val distanceMeters: Double? = null,
)

/** A completed workout, planned step by planned step against what was recorded. Worked out when it was matched. */
@Serializable
data class WorkoutComparisonDto(
    val workoutId: String,
    val activityId: String,
    val matchedBy: MatchMethod,
    @Serializable(with = IsoInstantSerializer::class)
    val matchedAt: Instant,
    val summary: ComplianceSummaryDto,
    /** Empty when the steps could not be lined up. */
    val steps: List<StepComparisonDto>,
    val repeats: List<RepeatResultDto>,
    val notes: List<ComparisonNote>,
)
