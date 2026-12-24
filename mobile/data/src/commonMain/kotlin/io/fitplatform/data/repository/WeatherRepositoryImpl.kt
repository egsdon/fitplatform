package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.Place
import io.fitplatform.domain.ServerClock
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
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The weather from Open-Meteo. It has a client of its own, so nothing of the account goes along: only the [Place], a
 * town's worth of the map. Not logged either.
 */
class WeatherRepositoryImpl(engine: HttpClientEngine, private val clock: Clock = ServerClock) : WeatherRepository {
    private val client = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 15_000
        }
    }
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun now(place: Place): Weather? = ask(place, "current" to "temperature_2m,weather_code,precipitation") { body ->
        val now = json.decodeFromString<Answer>(body).current
        Weather(place, kind(now.code, now.rain, FELT_NOW_MM), now.temperature, clock.now())
    }

    override suspend fun hours(place: Place): Forecast? = ask(
        place,
        "hourly" to "temperature_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,wind_speed_10m",
        // Hours as seconds since 1970, so they mean the same in every time zone. The days are UTC's: one more for the zones ahead or behind.
        "timeformat" to "unixtime", "forecast_days" to "4",
    ) { body ->
        val h = json.decodeFromString<Hours>(body).hourly
        val hours = h.time.indices.mapNotNull { i ->
            val temperature = h.temperature.getOrNull(i) ?: return@mapNotNull null
            val code = h.code.getOrNull(i) ?: return@mapNotNull null
            HourWeather(
                Instant.fromEpochSeconds(h.time[i]), kind(code, h.rain.getOrNull(i), FELT_HOUR_MM), temperature, h.feels.getOrNull(i) ?: temperature,
                h.chance.getOrNull(i) ?: 0, h.rain.getOrNull(i) ?: 0.0, h.wind.getOrNull(i) ?: 0.0, storm = code >= 95,
            )
        }
        Forecast(place, clock.now(), hours).takeIf { hours.isNotEmpty() }
    }

    override suspend fun day(place: Place, date: LocalDate): DayWeather? = ask(
        place,
        "daily" to "weather_code,temperature_2m_min,temperature_2m_max,precipitation_probability_max,wind_speed_10m_max",
        "timezone" to "auto", "start_date" to "$date", "end_date" to "$date",
    ) { body ->
        val d = json.decodeFromString<Days>(body).daily
        DayWeather(
            kind(d.code.firstOrNull() ?: return@ask null), d.low.firstOrNull() ?: return@ask null, d.high.firstOrNull() ?: return@ask null,
            d.chance.firstOrNull(), d.wind.firstOrNull() ?: 0.0,
        )
    }

    private suspend fun <T> ask(place: Place, vararg what: Pair<String, String>, read: (String) -> T?): T? = try {
        val response = client.get(URL) {
            parameter("latitude", place.latitude)
            parameter("longitude", place.longitude)
            what.forEach { (name, value) -> parameter(name, value) }
        }
        if (response.status.isSuccess()) read(response.bodyAsText()) else null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // No internet, or an answer that can't be read: the sky does without.
    }

    @Serializable
    private class Answer(val current: Current)

    @Serializable
    private class Hours(val hourly: Hourly)

    @Serializable
    private class Hourly(
        val time: List<Long>,
        @SerialName("temperature_2m") val temperature: List<Double?>,
        @SerialName("apparent_temperature") val feels: List<Double?> = emptyList(),
        @SerialName("precipitation_probability") val chance: List<Int?> = emptyList(),
        @SerialName("precipitation") val rain: List<Double?> = emptyList(),
        @SerialName("weather_code") val code: List<Int?>,
        @SerialName("wind_speed_10m") val wind: List<Double?> = emptyList(),
    )

    @Serializable
    private class Days(val daily: Daily)

    @Serializable
    private class Daily(
        @SerialName("weather_code") val code: List<Int?>,
        @SerialName("temperature_2m_min") val low: List<Double?>,
        @SerialName("temperature_2m_max") val high: List<Double?>,
        @SerialName("precipitation_probability_max") val chance: List<Int?> = emptyList(),
        @SerialName("wind_speed_10m_max") val wind: List<Double?> = emptyList(),
    )

    @Serializable
    private class Current(@SerialName("temperature_2m") val temperature: Double, @SerialName("weather_code") val code: Int, @SerialName("precipitation") val rain: Double? = null)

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

        /** The least rain that is felt, in mm: in the quarter of an hour "now" is, and in an hour. */
        private const val FELT_NOW_MM = 0.1
        private const val FELT_HOUR_MM = 0.2

        /** As [kind], but a trace of rain nobody outside would notice is only clouds. Unknown amounts count as told. */
        internal fun kind(code: Int, mm: Double?, felt: Double) =
            kind(code).let { if (it == WeatherKind.RAIN && code < 95 && mm != null && mm < felt) WeatherKind.CLOUDS else it }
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
                settings.putString(FORECAST, value.hours.joinToString(";") { h -> listOf(h.at.epochSeconds, h.kind.name, h.temperatureC, h.feelsC, h.rainChance, h.rainMm, h.windKmh, h.storm).joinToString(",") })
                settings.putLong(FORECAST_AT, value.at.toEpochMilliseconds())
            }
        }

    private fun hour(text: String): HourWeather? {
        val p = text.split(',').takeIf { it.size == 8 } ?: return null
        return HourWeather(
            Instant.fromEpochSeconds(p[0].toLongOrNull() ?: return null), WeatherKind.entries.firstOrNull { it.name == p[1] } ?: return null,
            p[2].toDoubleOrNull() ?: return null, p[3].toDoubleOrNull() ?: return null, p[4].toIntOrNull() ?: return null,
            p[5].toDoubleOrNull() ?: return null, p[6].toDoubleOrNull() ?: return null, p[7] == "true",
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
