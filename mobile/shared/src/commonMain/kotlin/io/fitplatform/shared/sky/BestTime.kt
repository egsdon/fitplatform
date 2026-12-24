package io.fitplatform.shared.sky

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.WeatherKind
import io.fitplatform.shared.Hours
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.best_dark
import io.fitplatform.shared.resources.best_degrees
import io.fitplatform.shared.resources.best_dry
import io.fitplatform.shared.resources.best_getting_dark
import io.fitplatform.shared.resources.best_light
import io.fitplatform.shared.resources.best_rain
import io.fitplatform.shared.resources.best_snow
import io.fitplatform.shared.resources.best_windy
import io.fitplatform.shared.uiText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** An hour a run could start at: [light] all the way, or only as it starts ([lightAtFirst]). [cost] is how much speaks against it: 0 is perfect. */
data class RunHour(val at: Instant, val hour: Int, val weather: HourWeather, val light: Boolean, val cost: Double, val lightAtFirst: Boolean = light) {
    val dry: Boolean get() = weather.dry
}

/** The hours of a day to run in, and the best of them. */
class RunHours(val hours: List<RunHour>, val best: Int) {
    val bestHour: RunHour get() = hours[best]
}

private val HourWeather.dry: Boolean get() = kind != WeatherKind.SNOW && rainChance < 50 && rainMm < 0.2

/**
 * When to run: the hour with the least against it. The weights are the app's own, not measured ones: rain and heat
 * count most, then the dark, the cold and wind, and last how far it is from when you usually run, so that on a day
 * that is fine throughout it is your own hour that comes up.
 */
object BestTime {
    /** The earliest and the latest hour to start. */
    private val STARTS = 6..21

    /** Hours to compare: with fewer there is nothing to choose. */
    private const val FEWEST = 2

    /** A forecast older than this says nothing any more. */
    private val LASTS = 12.hours

    /** The hours of [day] from [now] on for a run of [seconds]; null when it is too late, or without a forecast. */
    fun of(forecast: Forecast?, day: LocalDate, now: Instant, zone: TimeZone, seconds: Int?, usual: Int?, asOf: Instant = now): RunHours? {
        if (forecast == null || asOf - forecast.at > LASTS) return null
        val byHour = forecast.hours.associateBy { it.at }
        val length = (seconds ?: DEFAULT).coerceIn(MINUTE * 10, HOUR * 4)
        val spans = (length + HOUR - 1) / HOUR
        val hours = forecast.hours.mapNotNull { h ->
            val local = h.at.toLocalDateTime(zone)
            // The hour under way still counts for its first half.
            if (local.date != day || local.hour !in STARTS || h.at + 30.minutes < now) return@mapNotNull null
            val during = (0 until spans).map { byHour[h.at + it.hours] ?: return@mapNotNull null }
            val sky = SunTimes.sky(h.at, zone, forecast.place)
            val starts = sky.hour in sky.sunrise - TWILIGHT..sky.sunset + TWILIGHT
            val light = starts && sky.hour + length / 3600f <= sky.sunset + TWILIGHT
            val away = usual?.let { minOf(abs(local.hour - it), 5).toDouble() } ?: 0.0
            RunHour(h.at, local.hour, h, light, during.maxOf(::against) + (if (light) 0.0 else 6.0) + away, starts)
        }
        // Never into a storm.
        val open = hours.indices.filter { i -> (0 until spans).none { byHour[hours[i].at + it.hours]?.storm == true } }
        if (hours.size < FEWEST || open.isEmpty()) return null
        return RunHours(hours, open.minBy { hours[it].cost })
    }

    private fun against(h: HourWeather): Double {
        val heat = (h.feelsC - 15).coerceAtLeast(0.0) * 1.5
        val cold = (3 - h.feelsC).coerceAtLeast(0.0)
        val wet = h.rainChance * 0.12 + h.rainMm.coerceAtMost(3.0) * 6 + if (h.kind == WeatherKind.SNOW) 6 else 0
        val wind = (h.windKmh - 20).coerceAtLeast(0.0) * 0.4
        return heat + cold + wet + wind + if (h.storm) 40 else 0
    }

    /** The hour of the day most of the last runs started around; null with too few of them. */
    fun usualHour(runs: List<ActivitySummary>, zone: TimeZone): Int? =
        runs.filter { it.sport == Sport.RUNNING }.take(20).map { ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).hour }
            .sorted().takeIf { it.size >= 5 }?.let { it[it.size / 2] }

    /** "Dry, 9°, daylight", with the wind when there is much of it. */
    fun words(h: RunHour, units: UnitSystem): UiText {
        val c = h.weather.temperatureC
        return listOfNotNull(
            uiText(if (h.weather.kind == WeatherKind.SNOW) Res.string.best_snow else if (h.dry) Res.string.best_dry else Res.string.best_rain),
            uiText(Res.string.best_degrees, (if (units == UnitSystem.IMPERIAL) c * 9 / 5 + 32 else c).roundToInt().toString()),
            uiText(Res.string.best_windy).takeIf { h.weather.windKmh >= 30 },
            uiText(if (h.light) Res.string.best_light else if (h.lightAtFirst) Res.string.best_getting_dark else Res.string.best_dark),
        ).joinedBy(", ")
    }

    private const val MINUTE = 60
    private const val HOUR = 3600
    private const val DEFAULT = 45 * MINUTE

    /** Light enough to run this long before sunrise and after sunset, in hours. */
    private const val TWILIGHT = 0.4f
}

/** "17:00". */
internal fun RunHour.clock(): String = Hours.full(hour)
