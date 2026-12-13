package io.fitplatform.shared.activities

import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.minus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToLong
import kotlin.time.Instant

/** Display formatting for activities. Returns null when the value wasn't recorded, so nothing is made up. */
object ActivityFormat {

    private const val METERS_PER_FOOT = 0.3048

    fun usesPace(sport: Sport) = sport == Sport.RUNNING || sport == Sport.WALKING || sport == Sport.HIKING

    fun sportLabel(sport: Sport): String = when (sport) {
        Sport.RUNNING -> "Run"
        Sport.CYCLING -> "Ride"
        Sport.SWIMMING -> "Swim"
        Sport.WALKING -> "Walk"
        Sport.HIKING -> "Hike"
        Sport.STRENGTH -> "Strength"
        Sport.MULTISPORT -> "Multisport"
        Sport.OTHER -> "Other"
    }

    /** "5.20 km" / "3.23 mi". */
    fun distance(meters: Double?, units: UnitSystem): String? {
        if (meters == null) return null
        val value = if (units == UnitSystem.IMPERIAL) meters / Units.METERS_PER_MILE else meters / Units.METERS_PER_KM
        return "${fixed(value, 2)} ${if (units == UnitSystem.IMPERIAL) "mi" else "km"}"
    }

    /** "26:00" under an hour, "1:02:03" from an hour. */
    fun duration(seconds: Double?): String? {
        if (seconds == null || seconds < 0) return null
        val total = seconds.roundToLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
    }

    /** Time per km or mile, e.g. "5:00 /km". Null when not moving. */
    fun pace(speedMps: Double?, units: UnitSystem): String? {
        if (speedMps == null || speedMps <= 0.0) return null
        val unitMeters = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
        val secondsPerUnit = (unitMeters / speedMps).roundToLong()
        if (secondsPerUnit >= 100 * 60) return null // slower than 100 min per unit: standing, not a pace
        return "${secondsPerUnit / 60}:${two(secondsPerUnit % 60)} /${if (units == UnitSystem.IMPERIAL) "mi" else "km"}"
    }

    /** "28.8 km/h" / "17.9 mph". */
    fun speed(speedMps: Double?, units: UnitSystem): String? {
        if (speedMps == null || speedMps < 0.0) return null
        return if (units == UnitSystem.IMPERIAL) {
            "${fixed(speedMps * 3600 / Units.METERS_PER_MILE, 1)} mph"
        } else {
            "${fixed(speedMps * 3.6, 1)} km/h"
        }
    }

    /** Pace for foot sports, speed for everything else. */
    fun paceOrSpeed(sport: Sport, speedMps: Double?, units: UnitSystem): String? =
        if (usesPace(sport)) pace(speedMps, units) else speed(speedMps, units)

    fun elevation(meters: Double?, units: UnitSystem): String? {
        if (meters == null) return null
        return if (units == UnitSystem.IMPERIAL) "${(meters / METERS_PER_FOOT).roundToLong()} ft" else "${meters.roundToLong()} m"
    }

    /** "+12 m" / "−3 m" / "0 m": the climb or drop across a split. */
    fun elevationDiff(meters: Double?, units: UnitSystem): String? {
        if (meters == null) return null
        val value = if (units == UnitSystem.IMPERIAL) meters / METERS_PER_FOOT else meters
        val rounded = value.roundToLong()
        val sign = when {
            rounded > 0 -> "+"
            rounded < 0 -> "−"
            else -> ""
        }
        return "$sign${kotlin.math.abs(rounded)} ${if (units == UnitSystem.IMPERIAL) "ft" else "m"}"
    }

    /** "2.6 km": one decimal, for chart axes. */
    fun distanceShort(meters: Double, units: UnitSystem): String {
        val value = if (units == UnitSystem.IMPERIAL) meters / Units.METERS_PER_MILE else meters / Units.METERS_PER_KM
        return "${fixed(value, 1)} ${if (units == UnitSystem.IMPERIAL) "mi" else "km"}"
    }

    /** A split's row label: its number, or for a shorter last split its length ("0.20"). */
    fun splitLabel(index: Int, distanceM: Double, splitLengthM: Double): String =
        if (distanceM < splitLengthM - 1.0) fixed(distanceM / splitLengthM, 2) else index.toString()

    /** "Garmin FR965" from the FIT file's manufacturer and product names. */
    fun deviceName(manufacturer: String, product: String?): String {
        val maker = manufacturer.split('_', ' ').filter { it.isNotBlank() }
            .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
        return listOfNotNull(maker.ifBlank { null }, product?.takeIf { it.isNotBlank() }).joinToString(" ")
    }

    fun effortLabel(type: EffortType): String = when (type) {
        EffortType.KM_1 -> "1 km"
        EffortType.MILE_1 -> "1 mile"
        EffortType.KM_5 -> "5 km"
        EffortType.KM_10 -> "10 km"
        EffortType.HALF_MARATHON -> "Half marathon"
        EffortType.MARATHON -> "Marathon"
    }

    /** Where this effort ranks among all your runs; null outside your top three. */
    fun recordLabel(prRank: Int?): String? = when (prRank) {
        1 -> "Your best"
        2 -> "2nd best"
        3 -> "3rd best"
        else -> null
    }

    /**
     * Local start time where the activity happened (the device's offset), falling back to [fallbackZone].
     * "Today · 07:30", "Yesterday · 18:05", "Mon 1 Dec · 07:30", or with the year when it isn't this year.
     */
    fun startLabel(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone, today: LocalDate): String {
        val local = localStart(startAt, utcOffsetS, fallbackZone)
        val time = "${two(local.hour.toLong())}:${two(local.minute.toLong())}"
        val date = local.date
        val day = when {
            date == today -> "Today"
            date == today.minus(DatePeriod(days = 1)) -> "Yesterday"
            date.year == today.year -> "${shortDay(date)} ${date.day} ${shortMonth(date)}"
            else -> "${shortDay(date)} ${date.day} ${shortMonth(date)} ${date.year}"
        }
        return "$day · $time"
    }

    /** "December 2026", for grouping the list. */
    fun monthHeader(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone): String {
        val date = localStart(startAt, utcOffsetS, fallbackZone).date
        return "${date.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${date.year}"
    }

    fun localStart(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone): LocalDateTime {
        val zone = utcOffsetS?.let { FixedOffsetTimeZone(UtcOffset(seconds = it)) } ?: fallbackZone
        return startAt.toLocalDateTime(zone)
    }

    private fun shortDay(date: LocalDate) = date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    private fun shortMonth(date: LocalDate) = date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }

    private fun two(v: Long) = v.toString().padStart(2, '0')

    /** Fixed decimals without platform formatting (common code has no String.format). */
    private fun fixed(value: Double, decimals: Int): String {
        var factor = 1L
        repeat(decimals) { factor *= 10 }
        val rounded = (value * factor).roundToLong()
        val sign = if (rounded < 0) "-" else ""
        val scaled = kotlin.math.abs(rounded)
        val whole = scaled / factor
        val frac = (scaled % factor).toString().padStart(decimals, '0')
        return if (decimals == 0) "$sign$whole" else "$sign$whole.$frac"
    }
}

/** Decodes a Google encoded polyline (precision 5) into (lat, lng) pairs. */
fun decodePolyline(encoded: String): List<Pair<Double, Double>> {
    val points = ArrayList<Pair<Double, Double>>()
    var index = 0
    var lat = 0L
    var lng = 0L
    fun next(): Long? {
        var result = 0L
        var shift = 0
        while (true) {
            if (index >= encoded.length) return null
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
    }
    while (index < encoded.length) {
        val dLat = next() ?: break
        val dLng = next() ?: break
        lat += dLat
        lng += dLng
        points += lat / 1e5 to lng / 1e5
    }
    return points
}
