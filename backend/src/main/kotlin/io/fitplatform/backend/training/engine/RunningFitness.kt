package io.fitplatform.backend.training.engine

import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Running fitness from one race result or best effort, with the Daniels–Gilbert equations (Daniels and Gilbert,
 * "Oxygen Power", 1979): the oxygen cost of running at a speed, and the fraction of VO2max a runner can sustain
 * for a given time. Everything here is CALCULATED, method [METHOD], and only as good as the result it comes from.
 *
 * The paces it gives are the ones the plan needs: threshold (sustainable for about 60 minutes), interval (about
 * 11 minutes, where the sustainable fraction reaches 100 % of VO2max) and a predicted time for any race distance.
 * Easy running is not derived from it; plans use heart-rate zone 2 for that.
 */
class RunningFitness private constructor(
    /** ml/kg/min: the VO2max that this performance implies, not a lab measurement. */
    val vo2max: Double,
) {
    /** Seconds per km that can be held for [minutes]. */
    fun paceForMinutes(minutes: Double): Int = (60_000.0 / velocityFor(vo2max * sustainableFraction(minutes))).roundToInt()

    val thresholdSecondsPerKm: Int get() = paceForMinutes(THRESHOLD_MINUTES)
    val intervalSecondsPerKm: Int get() = paceForMinutes(INTERVAL_MINUTES)

    /**
     * Estimated pace in heart-rate zones 1 to 5, for turning planned time into distance: zones 1 to 3 at 55, 65 and
     * 75 % of VO2max (recovery, easy, steady), zone 4 at threshold pace, zone 5 at interval pace.
     */
    fun zonePaces(): Map<Int, Int> = mapOf(
        1 to paceAtFraction(0.55),
        2 to paceAtFraction(0.65),
        3 to paceAtFraction(0.75),
        4 to thresholdSecondsPerKm,
        5 to intervalSecondsPerKm,
    )

    private fun paceAtFraction(fraction: Double): Int = (60_000.0 / velocityFor(vo2max * fraction)).roundToInt()

    /** Predicted race time for [meters], in seconds: the time at which this VO2max is exactly what the pace needs. */
    fun predictSeconds(meters: Double): Int {
        var fast = 1.0
        var slow = 1000.0
        repeat(60) {
            val mid = (fast + slow) / 2
            if (impliedVo2max(meters, mid) > vo2max) fast = mid else slow = mid
        }
        return ((fast + slow) / 2 * 60).roundToInt()
    }

    override fun toString() = "RunningFitness(vo2max=${(vo2max * 10).roundToInt() / 10.0})"

    companion object {
        const val METHOD = "daniels-gilbert"
        const val THRESHOLD_MINUTES = 60.0
        const val INTERVAL_MINUTES = 11.0

        /** Results the equations are meant for: 1500 m to the marathon, 3.5 minutes to 5 hours. */
        const val MIN_METERS = 1500.0
        const val MAX_METERS = 42_195.0
        const val MIN_MINUTES = 3.5
        const val MAX_MINUTES = 300.0

        /** Null when the result is outside the range the equations cover or implies an impossible VO2max. */
        fun fromPerformance(meters: Double, seconds: Double): RunningFitness? {
            val minutes = seconds / 60
            if (meters !in MIN_METERS..MAX_METERS || minutes !in MIN_MINUTES..MAX_MINUTES) return null
            val vo2max = impliedVo2max(meters, minutes)
            return if (vo2max in 20.0..90.0) RunningFitness(vo2max) else null
        }

        /** VO2 (ml/kg/min) needed to run at [metersPerMinute]. */
        fun oxygenCost(metersPerMinute: Double): Double = -4.60 + 0.182258 * metersPerMinute + 0.000104 * metersPerMinute * metersPerMinute

        /** The fraction of VO2max that can be sustained for [minutes]. */
        fun sustainableFraction(minutes: Double): Double =
            0.8 + 0.1894393 * exp(-0.012778 * minutes) + 0.2989558 * exp(-0.1932605 * minutes)

        private fun impliedVo2max(meters: Double, minutes: Double) = oxygenCost(meters / minutes) / sustainableFraction(minutes)

        /** Inverse of [oxygenCost]: metres per minute. */
        private fun velocityFor(vo2: Double): Double {
            val a = 0.000104
            val b = 0.182258
            val c = -(4.60 + vo2)
            return (-b + sqrt(b * b - 4 * a * c)) / (2 * a)
        }
    }
}
