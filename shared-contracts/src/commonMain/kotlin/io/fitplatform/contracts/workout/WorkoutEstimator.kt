package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What the estimator may assume about the athlete. Anything left out is unknown: an estimate that needs it comes
 * back null, with the reason in [WorkoutEstimate.gaps]. Nothing is filled in with a guess.
 */
data class EstimateContext(
    /**
     * The athlete's usual pace in heart-rate zones 1 to 5, in seconds per km. Converts between time and distance
     * for steps without a pace or speed target, and places pace targets in a zone for the load.
     */
    val paceSecondsPerKmByZone: Map<Int, Int> = emptyMap(),
    /** Places heart-rate range targets in a zone. */
    val maxHr: Int? = null,
)

/** A planned workout's size: a calculated estimate, never a measurement. */
@Serializable
data class WorkoutEstimate(
    val durationSeconds: Int?,
    val distanceMeters: Int?,
    /**
     * Edwards load: minutes in each heart-rate zone weighted 1 to 5. The same method and scale as the training load
     * calculated for activities, so planned and actual compare.
     */
    val load: Int?,
    /** Why a value above is null. Empty when all three are known. */
    val gaps: Set<EstimateGap>,
)

@Serializable
enum class EstimateGap {
    /** A step ends on the lap button, a heart rate or a rep count, so how long it lasts is unknown. */
    OPEN_ENDED_STEP,

    /** Converting between pace and heart-rate zone needs the athlete's pace in each zone, which was not given. */
    NO_ZONE_PACES,

    /** A heart-rate range target needs max heart rate to place it in a zone. */
    NO_MAX_HR,

    /** A work step has no target that says how hard it is (open, cadence or power). */
    UNKNOWN_INTENSITY,
}

/**
 * Estimates a workout's duration, distance and load, as stored with every scheduled workout and summed into the
 * plan's weekly volume.
 *
 * How hard a step is (its heart-rate zone) comes from its target: the zone itself; a heart-rate range placed by
 * max heart rate; a pace or speed placed at the nearest of the athlete's zone paces. Steps without such a target
 * are assumed easy by intent: warm-up and cool-down zone 2, recovery zone 1, rest standing still (zone 0, no
 * distance). A work step without one is [EstimateGap.UNKNOWN_INTENSITY].
 */
object WorkoutEstimator {

    fun estimate(definition: WorkoutDefinition, context: EstimateContext = EstimateContext()): WorkoutEstimate {
        val gaps = mutableSetOf<EstimateGap>()
        val total = sum(definition.steps, definition.sport, context, gaps)
        return WorkoutEstimate(
            durationSeconds = total.seconds?.roundToInt(),
            distanceMeters = total.meters?.roundToInt(),
            load = total.load?.roundToInt(),
            gaps = gaps,
        )
    }

    /** The heart-rate zone (0 to 5) a fraction of max heart rate falls in, as in the Edwards load. */
    fun zoneOfMaxHr(fraction: Double): Int = when {
        fraction >= 0.9 -> 5
        fraction >= 0.8 -> 4
        fraction >= 0.7 -> 3
        fraction >= 0.6 -> 2
        fraction >= 0.5 -> 1
        else -> 0
    }

    /** The zone whose usual pace is nearest; on a tie, the easier one. Null if no zone paces are known. */
    fun zoneOfPace(secondsPerKm: Double, context: EstimateContext): Int? =
        context.paceSecondsPerKmByZone.entries
            .filter { it.key in 1..WorkoutValidation.ZONES && it.value > 0 }
            .minWithOrNull(compareBy<Map.Entry<Int, Int>> { abs(it.value - secondsPerKm) }.thenBy { it.key })
            ?.key

    private class Total(val seconds: Double?, val meters: Double?, val load: Double?) {
        operator fun plus(o: Total) = Total(seconds?.let { a -> o.seconds?.let { a + it } }, meters?.let { a -> o.meters?.let { a + it } }, load?.let { a -> o.load?.let { a + it } })

        operator fun times(n: Int) = Total(seconds?.times(n), meters?.times(n), load?.times(n))

        companion object {
            val ZERO = Total(0.0, 0.0, 0.0)
        }
    }

    private fun sum(steps: List<WorkoutStep>, sport: Sport, context: EstimateContext, gaps: MutableSet<EstimateGap>): Total =
        steps.fold(Total.ZERO) { acc, step ->
            acc + when (step) {
                is WorkoutStep.Single -> single(step, sport, context, gaps)
                is WorkoutStep.Repeat -> sum(step.steps, sport, context, gaps) * step.count.coerceAtLeast(0)
            }
        }

    private fun single(step: WorkoutStep.Single, sport: Sport, context: EstimateContext, gaps: MutableSet<EstimateGap>): Total {
        val zone = zone(step, context, gaps)
        // Metres per second; null when unknown. Strength and rest steps cover no distance.
        val speed: Double? = when {
            sport == Sport.STRENGTH -> 0.0
            step.target is StepTarget.Pace -> 1000.0 / step.target.secondsPerKm
            step.target is StepTarget.Speed -> (step.target.minMps + step.target.maxMps) / 2
            zone == 0 -> 0.0
            zone == null -> null
            else -> context.paceSecondsPerKmByZone[zone]?.takeIf { it > 0 }?.let { 1000.0 / it }
                ?: null.also { gaps += EstimateGap.NO_ZONE_PACES }
        }
        val seconds: Double?
        val meters: Double?
        when (val duration = step.duration) {
            is StepDuration.Time -> {
                seconds = duration.seconds.toDouble()
                meters = speed?.times(duration.seconds)
            }
            is StepDuration.Distance -> {
                meters = duration.meters.toDouble()
                seconds = speed?.takeIf { it > 0 }?.let { duration.meters / it }
                if (speed == 0.0) gaps += EstimateGap.UNKNOWN_INTENSITY
            }
            else -> {
                gaps += EstimateGap.OPEN_ENDED_STEP
                seconds = null
                meters = if (sport == Sport.STRENGTH) 0.0 else null
            }
        }
        val load = if (seconds != null && zone != null) seconds / 60 * zone else null
        return Total(seconds, meters, load)
    }

    private fun zone(step: WorkoutStep.Single, context: EstimateContext, gaps: MutableSet<EstimateGap>): Int? =
        when (val target = step.target) {
            is StepTarget.HeartRateZone -> target.zone
            is StepTarget.HeartRate -> context.maxHr?.takeIf { it > 0 }?.let { zoneOfMaxHr((target.minBpm + target.maxBpm) / 2.0 / it) }
                ?: null.also { gaps += EstimateGap.NO_MAX_HR }
            is StepTarget.Pace -> zoneOfPace(target.secondsPerKm.toDouble(), context) ?: null.also { gaps += EstimateGap.NO_ZONE_PACES }
            is StepTarget.Speed -> zoneOfPace(1000.0 / ((target.minMps + target.maxMps) / 2), context)
                ?: null.also { gaps += EstimateGap.NO_ZONE_PACES }
            StepTarget.Open, is StepTarget.Cadence, is StepTarget.Power -> when (step.intent) {
                StepIntent.REST -> 0
                StepIntent.RECOVERY -> 1
                StepIntent.WARMUP, StepIntent.COOLDOWN -> 2
                StepIntent.ACTIVE, StepIntent.OTHER -> null.also { gaps += EstimateGap.UNKNOWN_INTENSITY }
            }
        }
}
