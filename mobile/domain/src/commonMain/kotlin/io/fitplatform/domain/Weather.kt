package io.fitplatform.domain

import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Roughly where someone runs, in tenths of a degree: about the size of a town. Nothing finer is kept or sent. */
data class Place(val latTenths: Int, val lonTenths: Int) {
    val latitude: Double get() = latTenths / 10.0
    val longitude: Double get() = lonTenths / 10.0

    companion object {
        fun around(latitude: Double, longitude: Double) = Place((latitude * 10).roundToInt(), (longitude * 10).roundToInt())
    }
}

enum class WeatherKind { CLEAR, CLOUDS, RAIN, SNOW }

/** The weather at a [place], as the weather service had it [at] that moment. */
data class Weather(val place: Place, val kind: WeatherKind, val temperatureC: Double, val at: Instant)

/** What is forecast for the hour from [at]. [feelsC] counts wind and damp in; [storm] is thunder. */
data class HourWeather(
    val at: Instant,
    val kind: WeatherKind,
    val temperatureC: Double,
    val feelsC: Double,
    /** Percent. */
    val rainChance: Int,
    val rainMm: Double,
    val windKmh: Double,
    val storm: Boolean = false,
)

/** The coming [hours] at a [place], as they were forecast [at] that moment. */
data class Forecast(val place: Place, val at: Instant, val hours: List<HourWeather>)

/** What is forecast for one whole day. */
data class DayWeather(
    val kind: WeatherKind,
    val lowC: Double,
    val highC: Double,
    /** Percent; null when it isn't forecast that far ahead. */
    val rainChance: Int?,
    val windKmh: Double,
)

interface WeatherRepository {
    /** The weather at [place] now; null when it can't be asked for, such as without internet. */
    suspend fun now(place: Place): Weather?

    /** Today and the two days after it, hour by hour; null when it can't be asked for. */
    suspend fun hours(place: Place): Forecast?

    /** The day [date] at [place], at most 15 days ahead; null when it can't be asked for. */
    suspend fun day(place: Place, date: LocalDate): DayWeather?
}

/** What this phone remembers about the sky over the pages. */
interface SkySettings {
    /** Whether the sky moves; still, it saves battery. */
    var living: Boolean

    /** Where the last run with a route started, roughly. */
    var place: Place?

    /** The last weather heard. */
    var weather: Weather?

    /** The last forecast heard, for the best time to run also without internet. */
    var forecast: Forecast?
}
