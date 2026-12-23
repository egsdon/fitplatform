package io.fitplatform.contracts.units

import io.fitplatform.contracts.api.profile.UnitSystem
import kotlin.math.roundToLong

/** Storage is SI (metres, seconds, m/s). These helpers convert only at the edges. */
object Units {
    const val METERS_PER_KM = 1000.0
    const val METERS_PER_MILE = 1609.344

    fun mpsToSecondsPerKm(mps: Double): Double {
        require(mps > 0) { "speed must be positive" }
        return METERS_PER_KM / mps
    }

    fun mpsToSecondsPerMile(mps: Double): Double {
        require(mps > 0) { "speed must be positive" }
        return METERS_PER_MILE / mps
    }

    /** Pace in seconds per unit distance for the user's unit system. */
    fun pace(mps: Double, system: UnitSystem): Double = when (system) {
        UnitSystem.METRIC -> mpsToSecondsPerKm(mps)
        UnitSystem.IMPERIAL -> mpsToSecondsPerMile(mps)
    }

    /** 260.4 → "4:20"; 3725 → "1:02:05". Rounds to the nearest second. */
    fun formatDuration(seconds: Double): String {
        val total = seconds.roundToLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "$h:${m.pad()}:${s.pad()}" else "$m:${s.pad()}"
    }

    private fun Long.pad() = toString().padStart(2, '0')
}
