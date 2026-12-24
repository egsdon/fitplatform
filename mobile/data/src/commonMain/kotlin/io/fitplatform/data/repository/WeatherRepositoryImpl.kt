package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.weather.WeatherDto
import io.fitplatform.contracts.api.weather.WeatherSky
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.Place
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.Weather
import io.fitplatform.domain.WeatherKind
import io.fitplatform.domain.WeatherRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** The weather from the app's own server. Only the [Place] goes along: a town's worth of the map. */
class WeatherRepositoryImpl(private val api: FitApi, private val clock: Clock = ServerClock, private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() }) : WeatherRepository {
    /** The last answer: now, the coming hours and a day are in one. */
    private var last: Triple<Place, Instant, WeatherDto>? = null

    override suspend fun now(place: Place): Weather? {
        val now = clock.now()
        return ask(place)?.hours?.lastOrNull { it.at <= now && now - it.at < 1.hours }?.let { Weather(place, it.sky.kind(), it.temperatureC, now) }
    }

    override suspend fun hours(place: Place): Forecast? = ask(place)?.hours?.ifEmpty { null }?.let { hours ->
        Forecast(place, clock.now(), hours.map { HourWeather(it.at, it.sky.kind(), it.temperatureC, it.feelsC, it.rainMm, it.windKmh, it.storm) })
    }

    override suspend fun day(place: Place, date: LocalDate): DayWeather? =
        ask(place)?.days?.firstOrNull { it.date == date }?.let { DayWeather(it.sky.kind(), it.lowC, it.highC, it.windKmh) }

    private suspend fun ask(place: Place): WeatherDto? = try {
        val now = clock.now()
        last?.takeIf { (at, asked, _) -> at == place && now - asked in Duration.ZERO..KEPT }?.third
            ?: api.weather(place.latitude, place.longitude, zone().id).also { last = Triple(place, now, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // No internet, or no forecast on the server: the sky does without.
    }

    private companion object {
        val KEPT = 10.minutes
    }
}

private fun WeatherSky.kind() = when (this) {
    WeatherSky.CLEAR -> WeatherKind.CLEAR
    WeatherSky.CLOUDS -> WeatherKind.CLOUDS
    WeatherSky.RAIN -> WeatherKind.RAIN
    WeatherSky.SNOW -> WeatherKind.SNOW
}

class SkySettingsImpl(private val settings: Settings) : SkySettings {
    override var living: Boolean
        get() = settings.getBoolean(LIVING, true)
        set(value) = settings.putBoolean(LIVING, value)

    override var place: Place?
        get() = readPlace(PLACE)
        set(value) = writePlace(PLACE, value)

    override var weather: Weather?
        get() {
            val place = readPlace(WEATHER_PLACE) ?: return null
            val kind = WeatherKind.entries.firstOrNull { it.name == settings.getStringOrNull(WEATHER) } ?: return null
            return Weather(place, kind, settings.getDouble(TEMPERATURE, 0.0), Instant.fromEpochMilliseconds(settings.getLong(WEATHER_AT, 0)))
        }
        set(value) {
            writePlace(WEATHER_PLACE, value?.place)
            if (value == null) {
                listOf(WEATHER, TEMPERATURE, WEATHER_AT).forEach(settings::remove)
            } else {
                settings.putString(WEATHER, value.kind.name)
                settings.putDouble(TEMPERATURE, value.temperatureC)
                settings.putLong(WEATHER_AT, value.at.toEpochMilliseconds())
            }
        }

    override var forecast: Forecast?
        get() {
            val place = readPlace(FORECAST_PLACE) ?: return null
            val hours = settings.getStringOrNull(FORECAST)?.split(';')?.mapNotNull(::hour)?.ifEmpty { null } ?: return null
            return Forecast(place, Instant.fromEpochMilliseconds(settings.getLong(FORECAST_AT, 0)), hours)
        }
        set(value) {
            writePlace(FORECAST_PLACE, value?.place)
            if (value == null) {
                listOf(FORECAST, FORECAST_AT).forEach(settings::remove)
            } else {
                settings.putString(FORECAST, value.hours.joinToString(";") { h -> listOf(h.at.epochSeconds, h.kind.name, h.temperatureC, h.feelsC, h.rainMm, h.windKmh, h.storm).joinToString(",") })
                settings.putLong(FORECAST_AT, value.at.toEpochMilliseconds())
            }
        }

    private fun hour(text: String): HourWeather? {
        val p = text.split(',').takeIf { it.size == 7 } ?: return null
        return HourWeather(
            Instant.fromEpochSeconds(p[0].toLongOrNull() ?: return null), WeatherKind.entries.firstOrNull { it.name == p[1] } ?: return null,
            p[2].toDoubleOrNull() ?: return null, p[3].toDoubleOrNull() ?: return null, p[4].toDoubleOrNull() ?: return null,
            p[5].toDoubleOrNull() ?: return null, p[6] == "true",
        )
    }

    private fun readPlace(key: String): Place? {
        val (lat, lon) = settings.getStringOrNull(key)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return null
        return Place(lat, lon)
    }

    private fun writePlace(key: String, place: Place?) = if (place == null) settings.remove(key) else settings.putString(key, "${place.latTenths},${place.lonTenths}")

    private companion object {
        const val LIVING = "sky_living"
        const val PLACE = "sky_place"
        const val WEATHER = "sky_weather"
        const val WEATHER_PLACE = "sky_weather_place"
        const val TEMPERATURE = "sky_temperature"
        const val WEATHER_AT = "sky_weather_at"
        const val FORECAST = "sky_forecast"
        const val FORECAST_PLACE = "sky_forecast_place"
        const val FORECAST_AT = "sky_forecast_at"
    }
}
