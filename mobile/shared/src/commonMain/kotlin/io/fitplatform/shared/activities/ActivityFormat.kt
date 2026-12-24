package io.fitplatform.shared.activities

import io.fitplatform.shared.Hours
import io.fitplatform.shared.resources.hours_ago
import io.fitplatform.shared.resources.minutes_ago
import kotlin.math.roundToInt
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.resources.sports_other
import io.fitplatform.shared.resources.sports_multisport
import io.fitplatform.shared.resources.sports_strength
import io.fitplatform.shared.resources.sports_hiking
import io.fitplatform.shared.resources.sports_walking
import io.fitplatform.shared.resources.sports_swimming
import io.fitplatform.shared.resources.sports_cycling
import io.fitplatform.shared.resources.sports_running
import io.fitplatform.shared.resources.day_with_time
import io.fitplatform.shared.resources.unit_mph
import io.fitplatform.shared.resources.unit_kmh
import io.fitplatform.shared.resources.per_mile
import io.fitplatform.shared.resources.per_km
import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.displayName
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.benefit_anaerobic
import io.fitplatform.shared.resources.benefit_base
import io.fitplatform.shared.resources.benefit_recovery
import io.fitplatform.shared.resources.benefit_sprint
import io.fitplatform.shared.resources.benefit_tempo
import io.fitplatform.shared.resources.benefit_threshold
import io.fitplatform.shared.resources.benefit_vo2max
import io.fitplatform.shared.resources.date_today
import io.fitplatform.shared.resources.date_yesterday
import io.fitplatform.shared.resources.effort_mile
import io.fitplatform.shared.resources.fastest_10km
import io.fitplatform.shared.resources.fastest_1km
import io.fitplatform.shared.resources.fastest_5km
import io.fitplatform.shared.resources.fastest_half_marathon
import io.fitplatform.shared.resources.fastest_marathon
import io.fitplatform.shared.resources.fastest_mile
import io.fitplatform.shared.resources.race_half_marathon
import io.fitplatform.shared.resources.race_marathon
import io.fitplatform.shared.resources.record_best
import io.fitplatform.shared.resources.record_second
import io.fitplatform.shared.resources.record_third
import io.fitplatform.shared.resources.sport_cycling
import io.fitplatform.shared.resources.sport_hiking
import io.fitplatform.shared.resources.sport_multisport
import io.fitplatform.shared.resources.sport_other
import io.fitplatform.shared.resources.sport_running
import io.fitplatform.shared.resources.sport_strength
import io.fitplatform.shared.resources.sport_swimming
import io.fitplatform.shared.resources.sport_walking
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.resources.value_ft
import io.fitplatform.shared.resources.run_in_time
import io.fitplatform.shared.resources.value_km
import io.fitplatform.shared.resources.value_kmh
import io.fitplatform.shared.resources.value_m
import io.fitplatform.shared.resources.value_mi
import io.fitplatform.shared.resources.value_mph
import io.fitplatform.shared.resources.value_pace_km
import io.fitplatform.shared.resources.value_pace_mi
import io.fitplatform.shared.resources.value_watts
import io.fitplatform.shared.uiText
import kotlin.math.roundToLong
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/**
 * Display formatting for activities, as [UiText] in the phone's language (formats.xml). Returns null when the value
 * wasn't recorded, so nothing is made up.
 */
object ActivityFormat {

    /**
     * Garmin's name for a training effect's main benefit, said plainly: "Tempo", "Base". A name Garmin adds later is
     * shown as Garmin wrote it, in words; none at all is null.
     */
    fun benefit(label: String?): UiText? = when (label?.uppercase()) {
        null, "", "UNKNOWN", "NONE" -> null
        "RECOVERY" -> uiText(Res.string.benefit_recovery)
        "AEROBIC_BASE" -> uiText(Res.string.benefit_base)
        "TEMPO" -> uiText(Res.string.benefit_tempo)
        "LACTATE_THRESHOLD" -> uiText(Res.string.benefit_threshold)
        "VO2MAX", "VO2_MAX" -> uiText(Res.string.benefit_vo2max)
        "ANAEROBIC_CAPACITY" -> uiText(Res.string.benefit_anaerobic)
        "SPEED", "SPRINT" -> uiText(Res.string.benefit_sprint)
        else -> UiText.Plain(label.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() })
    }

    private const val METERS_PER_FOOT = 0.3048

    fun usesPace(sport: Sport) = sport == Sport.RUNNING || sport == Sport.WALKING || sport == Sport.HIKING

    fun sportLabel(sport: Sport): UiText = uiText(
        when (sport) {
            Sport.RUNNING -> Res.string.sport_running
            Sport.CYCLING -> Res.string.sport_cycling
            Sport.SWIMMING -> Res.string.sport_swimming
            Sport.WALKING -> Res.string.sport_walking
            Sport.HIKING -> Res.string.sport_hiking
            Sport.STRENGTH -> Res.string.sport_strength
            Sport.MULTISPORT -> Res.string.sport_multisport
            Sport.OTHER -> Res.string.sport_other
        },
    )

    /** "5.20 km" / "3.23 mi". */
    fun distance(meters: Double?, units: UnitSystem): UiText? {
        if (meters == null) return null
        val value = if (units == UnitSystem.IMPERIAL) meters / Units.METERS_PER_MILE else meters / Units.METERS_PER_KM
        return distanceUnit(UiText.Number(fixed(value, 2)), units)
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
    fun pace(speedMps: Double?, units: UnitSystem): UiText? {
        if (speedMps == null || speedMps <= 0.0) return null
        val unitMeters = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
        val secondsPerUnit = (unitMeters / speedMps).roundToLong()
        if (secondsPerUnit >= 100 * 60) return null // slower than 100 min per unit: standing, not a pace
        return perUnit("${secondsPerUnit / 60}:${two(secondsPerUnit % 60)}", units)
    }

    /** "5:00 /km" from minutes and seconds already written out. */
    fun perUnit(minutesSeconds: String, units: UnitSystem): UiText =
        uiText(if (units == UnitSystem.IMPERIAL) Res.string.value_pace_mi else Res.string.value_pace_km, minutesSeconds)

    /** "28.8 km/h" / "17.9 mph". */
    fun speed(speedMps: Double?, units: UnitSystem): UiText? {
        if (speedMps == null || speedMps < 0.0) return null
        return if (units == UnitSystem.IMPERIAL) {
            uiText(Res.string.value_mph, UiText.Number(fixed(speedMps * 3600 / Units.METERS_PER_MILE, 1)))
        } else {
            uiText(Res.string.value_kmh, UiText.Number(fixed(speedMps * 3.6, 1)))
        }
    }

    /** Pace for foot sports, speed for everything else. */
    fun paceOrSpeed(sport: Sport, speedMps: Double?, units: UnitSystem): UiText? =
        if (usesPace(sport)) pace(speedMps, units) else speed(speedMps, units)

    fun elevation(meters: Double?, units: UnitSystem): UiText? {
        if (meters == null) return null
        return if (units == UnitSystem.IMPERIAL) {
            uiText(Res.string.value_ft, (meters / METERS_PER_FOOT).roundToLong().toString())
        } else {
            uiText(Res.string.value_m, meters.roundToLong().toString())
        }
    }

    /** "+12 m" / "−3 m" / "0 m": the climb or drop across a split. */
    fun elevationDiff(meters: Double?, units: UnitSystem): UiText? {
        if (meters == null) return null
        val value = if (units == UnitSystem.IMPERIAL) meters / METERS_PER_FOOT else meters
        val rounded = value.roundToLong()
        val sign = when {
            rounded > 0 -> "+"
            rounded < 0 -> "−"
            else -> ""
        }
        return uiText(if (units == UnitSystem.IMPERIAL) Res.string.value_ft else Res.string.value_m, "$sign${kotlin.math.abs(rounded)}")
    }

    /** "8.4 km", "35 km": to a tenth, for where a glance is enough. Null when it wasn't recorded or there was none. */
    fun distanceRound(meters: Double?, units: UnitSystem): UiText? {
        if (meters == null || meters <= 0) return null
        return distanceUnit(distanceNumber(meters, units), units)
    }

    /** "8.4", "35": the same without its unit. */
    fun distanceNumber(meters: Double, units: UnitSystem): UiText =
        UiText.Number(fixed(if (units == UnitSystem.IMPERIAL) meters / Units.METERS_PER_MILE else meters / Units.METERS_PER_KM, 1).removeSuffix(".0"))

    /** How much it was: its distance, or its time where there is no distance (a strength session). */
    fun size(a: ActivitySummary, units: UnitSystem): UiText? =
        distanceRound(a.distanceM, units) ?: (a.movingS ?: a.elapsedS)?.let { TrainingFormat.hoursMinutes(it.roundToInt()) }

    /** "5:12", without its unit. */
    fun paceNumber(speedMps: Double?, units: UnitSystem): String? {
        if (speedMps == null || speedMps <= 0.0) return null
        val seconds = ((if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM) / speedMps).roundToLong()
        return if (seconds >= 100 * 60) null else "${seconds / 60}:${two(seconds % 60)}"
    }

    /** "25.4", without its unit. */
    fun speedNumber(speedMps: Double?, units: UnitSystem): UiText? =
        speedMps?.takeIf { it >= 0 }?.let { UiText.Number(fixed(it * 3600 / (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else 1000.0), 1)) }

    /** What [paceNumber] or [speedNumber] is in: "per km", "km/h". */
    fun paceOrSpeedUnit(sport: Sport, units: UnitSystem): UiText {
        val imperial = units == UnitSystem.IMPERIAL
        return uiText(
            if (usesPace(sport)) (if (imperial) Res.string.per_mile else Res.string.per_km) else (if (imperial) Res.string.unit_mph else Res.string.unit_kmh),
        )
    }

    fun paceOrSpeedNumber(sport: Sport, speedMps: Double?, units: UnitSystem): UiText? =
        if (usesPace(sport)) paceNumber(speedMps, units)?.let { UiText.Plain(it) } else speedNumber(speedMps, units)

    /** "5:12 per km", "25.4 km/h". */
    fun paceOrSpeedWords(sport: Sport, speedMps: Double?, units: UnitSystem): UiText? =
        paceOrSpeedNumber(sport, speedMps, units)?.let { listOf(it, paceOrSpeedUnit(sport, units)).joinedBy(" ") }

    /** The line under an activity's name on Today: "8.4 km in 34:22", "48 min". */
    fun lineWithSize(a: ActivitySummary, units: UnitSystem): UiText =
        inTime(size(a, units), if ((a.distanceM ?: 0.0) > 0) a.movingS ?: a.elapsedS else null)

    /** "13.1 km in 1:03:59", or the one of the two that is known. */
    fun inTime(size: UiText?, seconds: Double?): UiText {
        val time = duration(seconds)?.let { UiText.Plain(it) }
        return if (size != null && time != null) uiText(Res.string.run_in_time, size, time) else size ?: time ?: UiText.Plain("")
    }

    /** The line under an activity's size: "34:22, 5:38 per km", "Strength, 118 bpm". Runs go without saying. */
    fun line(a: ActivitySummary, units: UnitSystem): UiText {
        val moved = (a.distanceM ?: 0.0) > 0
        val speed = if (moved) paceOrSpeedWords(a.sport, a.avgSpeedMps, units) else null
        return listOfNotNull(
            if (a.sport == Sport.RUNNING && moved) null else sportLabel(a.sport),
            if (moved) duration(a.movingS ?: a.elapsedS)?.let { UiText.Plain(it) } else null,
            speed,
            if (speed == null) a.avgHr?.let { bpm(it) } else null,
        ).joinedBy(", ")
    }

    /** The sport of a list of activities: "Runs". */
    fun sportsLabel(sport: Sport): UiText = uiText(
        when (sport) {
            Sport.RUNNING -> Res.string.sports_running
            Sport.CYCLING -> Res.string.sports_cycling
            Sport.SWIMMING -> Res.string.sports_swimming
            Sport.WALKING -> Res.string.sports_walking
            Sport.HIKING -> Res.string.sports_hiking
            Sport.STRENGTH -> Res.string.sports_strength
            Sport.MULTISPORT -> Res.string.sports_multisport
            Sport.OTHER -> Res.string.sports_other
        },
    )

    /** "2.6 km": one decimal, for chart axes. */
    fun distanceShort(meters: Double, units: UnitSystem): UiText {
        val value = if (units == UnitSystem.IMPERIAL) meters / Units.METERS_PER_MILE else meters / Units.METERS_PER_KM
        return distanceUnit(UiText.Number(fixed(value, 1)), units)
    }

    /** [number] km or mi. */
    fun distanceUnit(number: Any, units: UnitSystem): UiText =
        uiText(if (units == UnitSystem.IMPERIAL) Res.string.value_mi else Res.string.value_km, number)

    fun bpm(value: Number): UiText = uiText(Res.string.value_bpm, value.toLong().toString())

    fun watts(value: Number): UiText = uiText(Res.string.value_watts, value.toLong().toString())

    /** A split's row label: its number, or for a shorter last split its length ("0.20"). */
    fun splitLabel(index: Int, distanceM: Double, splitLengthM: Double): UiText =
        if (distanceM < splitLengthM - 1.0) UiText.Number(fixed(distanceM / splitLengthM, 2)) else UiText.Plain(index.toString())

    /** "Garmin Forerunner 965" from the FIT file's manufacturer and product names. */
    fun deviceName(manufacturer: String, product: String?): String = DeviceDto(manufacturer, product).displayName()

    fun effortLabel(type: EffortType): UiText = when (type) {
        EffortType.KM_1 -> uiText(Res.string.value_km, "1")
        EffortType.MILE_1 -> uiText(Res.string.effort_mile)
        EffortType.KM_5 -> uiText(Res.string.value_km, "5")
        EffortType.KM_10 -> uiText(Res.string.value_km, "10")
        EffortType.HALF_MARATHON -> uiText(Res.string.race_half_marathon)
        EffortType.MARATHON -> uiText(Res.string.race_marathon)
    }

    /** "Fastest half marathon": your best time over an effort's distance. */
    fun fastest(type: EffortType): UiText = uiText(
        when (type) {
            EffortType.KM_1 -> Res.string.fastest_1km
            EffortType.MILE_1 -> Res.string.fastest_mile
            EffortType.KM_5 -> Res.string.fastest_5km
            EffortType.KM_10 -> Res.string.fastest_10km
            EffortType.HALF_MARATHON -> Res.string.fastest_half_marathon
            EffortType.MARATHON -> Res.string.fastest_marathon
        },
    )

    /** Where this effort ranks among all your runs; null outside your top three. */
    fun recordLabel(prRank: Int?): UiText? = when (prRank) {
        1 -> uiText(Res.string.record_best)
        2 -> uiText(Res.string.record_second)
        3 -> uiText(Res.string.record_third)
        else -> null
    }

    /**
     * Local start time where the activity happened (the device's offset), falling back to [fallbackZone].
     * "Today · 07:30", "Yesterday · 18:05", "Mon 1 Dec · 07:30", or with the year when it isn't this year.
     */
    fun startLabel(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone, today: LocalDate): UiText {
        val local = localStart(startAt, utcOffsetS, fallbackZone)
        val time = clockTime(local)
        val date = local.date
        val day = when (date) {
            today -> uiText(Res.string.date_today)
            today.minus(DatePeriod(days = 1)) -> uiText(Res.string.date_yesterday)
            else -> Dates.date(date, today.year)
        }
        return listOf(day, UiText.Plain(time)).joinedBy()
    }

    /** "Today, 07:30", "Friday, 20:51" in the last week, "Sunday 13 December, 09:12" before that. */
    fun startWords(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone, today: LocalDate): UiText {
        val local = localStart(startAt, utcOffsetS, fallbackZone)
        return uiText(Res.string.day_with_time, Dates.dayWords(local.date, today), clockTime(local))
    }

    /** "20 minutes ago", "7 hours ago" within a day, then as [startWords]. */
    fun feedTime(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone, now: Instant): UiText {
        val minutes = (now - startAt).inWholeMinutes.coerceAtLeast(0).toInt()
        return when {
            minutes < 60 -> UiText.Counted(Res.plurals.minutes_ago, minutes.coerceAtLeast(1))
            minutes < 24 * 60 -> UiText.Counted(Res.plurals.hours_ago, minutes / 60)
            else -> startWords(startAt, utcOffsetS, fallbackZone, now.toLocalDateTime(fallbackZone).date)
        }
    }

    fun clockTime(at: LocalDateTime): String = Hours.time(at.hour, at.minute)

    fun localStart(startAt: Instant, utcOffsetS: Int?, fallbackZone: TimeZone): LocalDateTime {
        val zone = utcOffsetS?.let { FixedOffsetTimeZone(UtcOffset(seconds = it)) } ?: fallbackZone
        return startAt.toLocalDateTime(zone)
    }

    private fun two(v: Long) = v.toString().padStart(2, '0')

    /** Fixed decimals without platform formatting (common code has no String.format), with "." as the point. */
    fun fixed(value: Double, decimals: Int): String {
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
