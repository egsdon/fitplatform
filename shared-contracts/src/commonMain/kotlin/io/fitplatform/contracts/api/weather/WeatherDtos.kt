package io.fitplatform.contracts.api.weather

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class WeatherSky { CLEAR, CLOUDS, RAIN, SNOW }

/** The forecast for the hour from [at]. [feelsC] counts wind and damp in; [storm] is thunder. */
@Serializable
data class WeatherHourDto(
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    val sky: WeatherSky,
    val temperatureC: Double,
    val feelsC: Double,
    val rainMm: Double,
    val windKmh: Double,
    val storm: Boolean = false,
)

@Serializable
data class WeatherDayDto(val date: LocalDate, val sky: WeatherSky, val lowC: Double, val highC: Double, val windKmh: Double)

/** [hours] from the one under way, about three days of them; [days] from today, about two weeks. */
@Serializable
data class WeatherDto(val hours: List<WeatherHourDto>, val days: List<WeatherDayDto>)
