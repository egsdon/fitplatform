package io.fitplatform.data

import com.russhwolf.settings.MapSettings
import io.fitplatform.data.repository.SkySettingsImpl
import io.fitplatform.data.repository.WeatherRepositoryImpl
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.Place
import io.fitplatform.domain.WeatherKind
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

class WeatherRepositoryTest {
    private val place = Place.around(52.5163, 13.3777)

    @Test
    fun onlyATownsWorthOfThePlaceIsSent() = runTest {
        val asked = mutableListOf<HttpRequestData>()
        val weather = WeatherRepositoryImpl(
            MockEngine {
                asked += it
                respond("""{"latitude":52.5,"elevation":38,"current_units":{"temperature_2m":"°C"},"current":{"time":"2026-12-22T12:00","interval":900,"temperature_2m":-1.4,"weather_code":73}}""")
            },
        ).now(place)
        assertEquals(WeatherKind.SNOW, assertNotNull(weather).kind)
        assertEquals(-1.4, weather.temperatureC)
        val url = asked.single().url
        assertEquals("52.5", url.parameters["latitude"])
        assertEquals("13.4", url.parameters["longitude"])
        assertEquals(setOf("latitude", "longitude", "current"), url.parameters.names())
        assertNull(asked.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun aTraceOfRainIsOnlyClouds() = runTest {
        suspend fun now(code: Int, rain: String) =
            WeatherRepositoryImpl(MockEngine { respond("{\"current\":{\"temperature_2m\":5.0,\"weather_code\":$code$rain}}") }).now(place)?.kind
        assertEquals(WeatherKind.CLOUDS, now(51, ",\"precipitation\":0.03"))
        assertEquals(WeatherKind.RAIN, now(61, ",\"precipitation\":0.3"))
        assertEquals(WeatherKind.RAIN, now(61, ""), "an amount that isn't told changes nothing")
        assertEquals(WeatherKind.RAIN, now(95, ",\"precipitation\":0.0"), "thunder is heard also when it is dry")
    }

    @Test
    fun theComingHoursAndWhatIsKeptOfThem() = runTest {
        val asked = mutableListOf<HttpRequestData>()
        val body = """{"hourly":{"time":[1797940800,1797944400,1797948000],"temperature_2m":[4.1,3.8,null],"apparent_temperature":[1.2,0.4,null],
            "precipitation_probability":[10,null,0],"precipitation":[0.0,0.4,0.0],"weather_code":[3,95,0],"wind_speed_10m":[12.5,31.0,8.0]}}"""
        val f = assertNotNull(WeatherRepositoryImpl(MockEngine { asked += it; respond(body) }).hours(place))
        val url = asked.single().url
        assertEquals(setOf("latitude", "longitude", "hourly", "timeformat", "forecast_days"), url.parameters.names())
        assertEquals("52.5", url.parameters["latitude"])
        assertEquals(
            listOf(
                HourWeather(Instant.fromEpochSeconds(1797940800), WeatherKind.CLOUDS, 4.1, 1.2, 10, 0.0, 12.5),
                HourWeather(Instant.fromEpochSeconds(1797944400), WeatherKind.RAIN, 3.8, 0.4, 0, 0.4, 31.0, storm = true),
            ),
            f.hours,
        )
        val saved = SkySettingsImpl(MapSettings())
        assertNull(saved.forecast)
        saved.forecast = f
        assertEquals(f.hours, saved.forecast?.hours)
        assertEquals(place, saved.forecast?.place)
        saved.forecast = null
        assertNull(saved.forecast)
        assertNull(WeatherRepositoryImpl(MockEngine { respond("""{"hourly":{"time":[],"temperature_2m":[],"weather_code":[]}}""") }).hours(place))
    }

    @Test
    fun theWeatherOfOneDay() = runTest {
        val asked = mutableListOf<HttpRequestData>()
        val body = """{"daily":{"time":["2027-01-03"],"weather_code":[61],"temperature_2m_min":[2.1],"temperature_2m_max":[8.6],"precipitation_probability_max":[null],"wind_speed_10m_max":[14.2]}}"""
        val day = WeatherRepositoryImpl(MockEngine { asked += it; respond(body) }).day(place, LocalDate(2027, 1, 3))
        assertEquals(DayWeather(WeatherKind.RAIN, 2.1, 8.6, null, 14.2), day)
        val url = asked.single().url
        assertEquals(setOf("latitude", "longitude", "daily", "timezone", "start_date", "end_date"), url.parameters.names())
        assertEquals("2027-01-03", url.parameters["start_date"])
        assertEquals("52.5", url.parameters["latitude"])
        assertNull(WeatherRepositoryImpl(MockEngine { respond("""{"daily":{"weather_code":[null],"temperature_2m_min":[null],"temperature_2m_max":[null]}}""") }).day(place, LocalDate(2027, 1, 3)))
    }

    @Test
    fun withoutAnAnswerThereIsNoWeather() = runTest {
        assertNull(WeatherRepositoryImpl(MockEngine { respond("busy", HttpStatusCode.TooManyRequests) }).now(place))
        assertNull(WeatherRepositoryImpl(MockEngine { respond("""{"current":{}}""") }).now(place))
        assertNull(WeatherRepositoryImpl(MockEngine { throw kotlinx.io.IOException("offline") }).now(place))
    }

    @Test
    fun theWeatherCodes() {
        val kinds = mapOf(0 to WeatherKind.CLEAR, 1 to WeatherKind.CLEAR, 2 to WeatherKind.CLOUDS, 3 to WeatherKind.CLOUDS, 45 to WeatherKind.CLOUDS, 51 to WeatherKind.RAIN, 65 to WeatherKind.RAIN, 71 to WeatherKind.SNOW, 77 to WeatherKind.SNOW, 80 to WeatherKind.RAIN, 86 to WeatherKind.SNOW, 95 to WeatherKind.RAIN)
        for ((code, kind) in kinds) assertEquals(kind, WeatherRepositoryImpl.kind(code), "code $code")
    }
}
