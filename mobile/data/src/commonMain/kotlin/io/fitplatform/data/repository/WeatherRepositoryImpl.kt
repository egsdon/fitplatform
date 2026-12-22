package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.domain.Place
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.Weather
import io.fitplatform.domain.WeatherKind
import io.fitplatform.domain.WeatherRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The weather from Open-Meteo. It has a client of its own, so nothing of the account goes along: only the [Place], a
 * town's worth of the map. Not logged either.
 */
class WeatherRepositoryImpl(engine: HttpClientEngine, private val clock: Clock = Clock.System) : WeatherRepository {
    private val client = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 15_000
        }
    }
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun now(place: Place): Weather? = try {
        val response = client.get(URL) {
            parameter("latitude", place.latitude)
            parameter("longitude", place.longitude)
            parameter("current", "temperature_2m,weather_code")
        }
        if (!response.status.isSuccess()) {
            null
        } else {
            val now = json.decodeFromString<Answer>(response.bodyAsText()).current
            Weather(place, kind(now.code), now.temperature, clock.now())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // No internet, or an answer that can't be read: the sky does without.
    }

    @Serializable
    private class Answer(val current: Current)

    @Serializable
    private class Current(@SerialName("temperature_2m") val temperature: Double, @SerialName("weather_code") val code: Int)

    companion object {
        private const val URL = "https://api.open-meteo.com/v1/forecast"

        /** From the WMO's weather codes: fog counts as clouds, thunder as rain. */
        internal fun kind(code: Int) = when (code) {
            0, 1 -> WeatherKind.CLEAR
            in 2..48 -> WeatherKind.CLOUDS
            in 71..77, 85, 86 -> WeatherKind.SNOW
            in 51..99 -> WeatherKind.RAIN
            else -> WeatherKind.CLOUDS
        }
    }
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
    }
}
