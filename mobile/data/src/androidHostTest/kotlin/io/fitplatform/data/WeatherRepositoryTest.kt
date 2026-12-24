package io.fitplatform.data

import com.russhwolf.settings.MapSettings
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.repository.SkySettingsImpl
import io.fitplatform.data.repository.WeatherRepositoryImpl
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.Place
import io.fitplatform.domain.WeatherKind
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class WeatherRepositoryTest {
    private val place = Place.around(52.5163, 13.3777)
    private var now = Instant.parse("2026-12-24T08:40:00Z")
    private val clock = object : Clock { override fun now() = now }
    private val asked = mutableListOf<HttpRequestData>()
    private val told = """{"hours":[
        {"at":"2026-12-24T08:00:00Z","sky":"SNOW","temperatureC":-1.4,"feelsC":-5.0,"rainMm":0.6,"windKmh":14.0},
        {"at":"2026-12-24T09:00:00Z","sky":"RAIN","temperatureC":0.4,"feelsC":-2.0,"rainMm":1.2,"windKmh":31.0,"storm":true}],
        "days":[{"date":"2026-12-24","sky":"SNOW","lowC":-3.0,"highC":1.5,"windKmh":31.0}]}"""

    private fun weather(status: HttpStatusCode = HttpStatusCode.OK, body: String = told) = WeatherRepositoryImpl(
        FitApi(
            MockEngine { asked += it; respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }, ApiConfig("http://test.local/"),
            SessionManager(MemoryTokenStore(StoredTokens("u1", "access", "refresh"))),
        ),
        clock, { TimeZone.of("Europe/Berlin") },
    )

    @Test
    fun nowTheHoursAndTheDayComeFromOneAnswer() = runTest {
        val weather = weather()
        val at = assertNotNull(weather.now(place))
        assertEquals(WeatherKind.SNOW to -1.4, at.kind to at.temperatureC)
        val forecast = assertNotNull(weather.hours(place))
        assertEquals(HourWeather(Instant.parse("2026-12-24T09:00:00Z"), WeatherKind.RAIN, 0.4, -2.0, 1.2, 31.0, storm = true), forecast.hours[1])
        assertEquals(DayWeather(WeatherKind.SNOW, -3.0, 1.5, 31.0), weather.day(place, LocalDate(2026, 12, 24)))
        assertNull(weather.day(place, LocalDate(2027, 1, 30)), "further ahead than there is a forecast")
        val url = asked.single().url
        assertEquals("test.local", url.host, "only the app's own server is asked")
        assertEquals(listOf("52.5", "13.4", "Europe/Berlin"), listOf("lat", "lng", "zone").map { url.parameters[it] })
        now += 20.minutes
        assertEquals(WeatherKind.RAIN, weather.now(place)?.kind)
        assertEquals(2, asked.size, "asked again after a while")
        now += 3.hours
        assertNull(weather.now(place), "a forecast that has run out says nothing about now")

        val saved = SkySettingsImpl(MapSettings())
        assertNull(saved.forecast)
        saved.forecast = forecast
        assertEquals(forecast.hours, saved.forecast?.hours)
        assertEquals(place, saved.forecast?.place)
        saved.forecast = null
        assertNull(saved.forecast)
    }

    @Test
    fun withoutAnAnswerThereIsNoWeather() = runTest {
        assertNull(weather(HttpStatusCode.ServiceUnavailable, """{"title":"No forecast","status":503,"code":"WEATHER_UNAVAILABLE"}""").now(place))
        assertNull(weather(body = "busy").hours(place))
    }
}
