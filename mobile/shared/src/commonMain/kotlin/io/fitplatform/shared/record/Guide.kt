package io.fitplatform.shared.record

import io.fitplatform.contracts.api.plan.HeartRateZoneDto
import io.fitplatform.contracts.fit.TrackLap
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.expandedSteps
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** The workout a recording follows, and how far it has come. [step] is past the last one once it is done. */
@Serializable
data class Guide(
    val definition: WorkoutDefinition,
    val step: Int = 0,
    /** When and where the step began: on the run's clock without pauses, with them, and in metres. */
    val fromTimerMs: Long = 0,
    val fromMs: Long = 0,
    val fromM: Double = 0.0,
    val laps: List<TrackLap> = emptyList(),
) {
    private val steps: List<WorkoutStep.Single> get() = definition.expandedSteps()
    val now: WorkoutStep.Single? get() = steps.getOrNull(step)
    val next: WorkoutStep.Single? get() = steps.getOrNull(step + 1)
    val done: Boolean get() = step >= steps.size

    /** The step ends by itself; otherwise Next does it. A pulse ends one only with a strap, a distance not on a treadmill. */
    fun endsItself(hasHr: Boolean, indoor: Boolean = false): Boolean = when (now?.duration) {
        is StepDuration.Time -> true
        is StepDuration.Distance -> !indoor
        is StepDuration.HeartRateBelow, is StepDuration.HeartRateAbove -> hasHr
        else -> false
    }

    /** What is left of the step: seconds or metres; null when it ends otherwise. */
    fun secondsLeft(timerMs: Long): Int? = (now?.duration as? StepDuration.Time)?.let { ((it.seconds * 1000L - (timerMs - fromTimerMs)).coerceAtLeast(0) + 999).toInt() / 1000 }
    fun metersLeft(distanceM: Double): Int? = (now?.duration as? StepDuration.Distance)?.let { (it.meters - (distanceM - fromM)).coerceAtLeast(0.0).roundToInt() }

    /** Where it stands after this moment: the same, or in a later step. */
    fun at(timerMs: Long, elapsedMs: Long, distanceM: Double, hr: Int?): Guide {
        val over = when (val d = now?.duration) {
            is StepDuration.Time -> timerMs - fromTimerMs >= d.seconds * 1000L
            is StepDuration.Distance -> distanceM - fromM >= d.meters
            // Not in its first seconds: the pulse follows slowly.
            is StepDuration.HeartRateBelow -> hr != null && hr < d.bpm && timerMs - fromTimerMs >= SETTLE_MS
            is StepDuration.HeartRateAbove -> hr != null && hr > d.bpm && timerMs - fromTimerMs >= SETTLE_MS
            else -> false
        }
        if (!over) return this
        // A step by time ended when its time was up, however late one looks.
        val late = (now?.duration as? StepDuration.Time)?.let { timerMs - fromTimerMs - it.seconds * 1000L } ?: 0
        return next(timerMs - late, elapsedMs - late, distanceM).at(timerMs, elapsedMs, distanceM, hr)
    }

    fun next(timerMs: Long, elapsedMs: Long, distanceM: Double): Guide =
        if (done) this else copy(step = step + 1, fromTimerMs = timerMs, fromMs = elapsedMs, fromM = distanceM, laps = laps + lap(timerMs, elapsedMs, distanceM, step))

    /** The laps of a run that ends here, with what came after the last step, or was left of one. */
    fun lapsUntil(timerMs: Long, elapsedMs: Long, distanceM: Double): List<TrackLap> =
        if (timerMs - fromTimerMs < SHORTEST_MS) laps else laps + lap(timerMs, elapsedMs, distanceM, step.takeUnless { done })

    private fun lap(timerMs: Long, elapsedMs: Long, distanceM: Double, step: Int?) = TrackLap(fromMs, elapsedMs, timerMs - fromTimerMs, distanceM - fromM, step)
}

/** How it goes against a step's target. */
enum class Effort { FASTER, GOOD, SLOWER }

/** Null without a target the phone can measure, or before there is a pace or pulse. */
fun effort(target: StepTarget, speedMps: Double?, hr: Int?, zones: List<HeartRateZoneDto>): Effort? {
    fun beats(min: Int, max: Int) = hr?.let { if (it < min) Effort.FASTER else if (it > max) Effort.SLOWER else Effort.GOOD }
    return when (target) {
        is StepTarget.Pace -> speedMps?.takeIf { it > 0 }?.let { 1000 / it }?.let {
            // GPS wanders a few seconds a kilometre by itself.
            if (it > target.slowestSecondsPerKm + PACE_SLACK_S) Effort.FASTER else if (it < target.fastestSecondsPerKm - PACE_SLACK_S) Effort.SLOWER else Effort.GOOD
        }
        is StepTarget.Speed -> speedMps?.let { if (it < target.minMps) Effort.FASTER else if (it > target.maxMps) Effort.SLOWER else Effort.GOOD }
        is StepTarget.HeartRate -> beats(target.minBpm, target.maxBpm)
        is StepTarget.HeartRateZone -> zones.firstOrNull { it.zone == target.zone }?.let { beats(it.minBpm, it.maxBpm) }
        else -> null
    }
}

private const val PACE_SLACK_S = 4
private const val SETTLE_MS = 10_000L
private const val SHORTEST_MS = 1_000L
