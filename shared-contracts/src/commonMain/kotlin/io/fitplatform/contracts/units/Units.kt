package io.fitplatform.contracts.units

import io.fitplatform.contracts.api.profile.UnitSystem
import kotlin.math.roundToLong

/** Storage is SI (metres, seconds, m/s). These helpers convert only at the edges. */
object Units {
    const val METERS_PER_KM = 1000.0
    const val METERS_PER_MILE = 1609.344

    /** 260 s/km (4:20/km) → 3.846 m/s. */
    fun secondsPerKmToMps(secondsPerKm: Double): Double {
        require(secondsPerKm > 0) { "pace must be positive" }
        return METERS_PER_KM / secondsPerKm
    }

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

    /** 10012.4 m → "10.01 km" / "6.22 mi". */
    fun formatDistance(meters: Double, system: UnitSystem, decimals: Int = 2): String {
        val (value, unit) = when (system) {
            UnitSystem.METRIC -> meters / METERS_PER_KM to "km"
            UnitSystem.IMPERIAL -> meters / METERS_PER_MILE to "mi"
        }
        return "${value.toFixed(decimals)} $unit"
    }

    fun paceUnitLabel(system: UnitSystem): String = when (system) {
        UnitSystem.METRIC -> "/km"
        UnitSystem.IMPERIAL -> "/mi"
    }

    private fun Long.pad() = toString().padStart(2, '0')

    private fun Double.toFixed(decimals: Int): String {
        var factor = 1L
        repeat(decimals) { factor *= 10 }
        val scaled = (this * factor).roundToLong()
        val whole = scaled / factor
        val frac = kotlin.math.abs(scaled % factor)
        return if (decimals == 0) whole.toString() else "$whole.${frac.toString().padStart(decimals, '0')}"
    }
}
