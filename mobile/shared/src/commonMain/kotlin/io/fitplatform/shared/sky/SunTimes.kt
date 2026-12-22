package io.fitplatform.shared.sky

import io.fitplatform.designsystem.SkyTime
import io.fitplatform.domain.Place
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toLocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.time.Instant

/** The sun and the moon, worked out on the phone: NOAA's short formulas, right to a few minutes. */
internal object SunTimes {
    /**
     * Sunrise and sunset in hours of the local clock on the day of [local], which is [offsetHours] ahead of UTC. Where
     * the sun doesn't rise or set that day, it is given an hour of day or of night, for there to be both.
     */
    fun of(local: LocalDateTime, latitude: Double, longitude: Double, offsetHours: Double): Pair<Float, Float> {
        val g = 2 * PI / 365 * (local.date.dayOfYear - 1 + (local.hour - 12) / 24.0)
        val late = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val tilt = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val lat = latitude.coerceIn(-89.0, 89.0) * PI / 180
        // The sun's upper edge on the horizon, bent light included.
        val half = acos((cos(90.833 * PI / 180) / (cos(lat) * cos(tilt)) - tan(lat) * tan(tilt)).coerceIn(-1.0, 1.0)) * 12 / PI
        val noon = 12 - longitude / 15 - late / 60 + offsetHours
        val h = half.coerceIn(0.5, 11.5)
        return (noon - h).toFloat() to (noon + h).toFloat()
    }

    /** How far the moon is from one new moon (0) to the next (1). */
    fun moonAge(at: Instant): Float {
        val days = at.toEpochMilliseconds() / 86_400_000.0
        val age = ((days - NEW_MOON) / MONTH) % 1
        return (if (age < 0) age + 1 else age).toFloat()
    }

    /** New on 6 January 2000 at 18:14 UTC. */
    private const val NEW_MOON = 10_962.76
    private const val MONTH = 29.530588

    /**
     * The sky at [at] by a clock [offset] ahead of UTC, over [place]. Without a place, or with one in another part of the
     * world than the clock (someone away from where they run), it is the middle of the clock's own time zone in Europe's latitudes.
     */
    fun sky(at: Instant, offset: UtcOffset, place: Place?): SkyTime {
        val hours = offset.totalSeconds / 3600.0
        val near = place?.takeIf { abs(it.longitude / 15 - hours) <= 3.5 }
        val local = at.toLocalDateTime(FixedOffsetTimeZone(offset))
        val (rise, set) = of(local, near?.latitude ?: 45.0, near?.longitude ?: (hours * 15), hours)
        return SkyTime(local.hour + local.minute / 60f, rise, set, moonAge(at))
    }

    fun sky(at: Instant, zone: TimeZone, place: Place?) = sky(at, zone.offsetAt(at), place)
}
