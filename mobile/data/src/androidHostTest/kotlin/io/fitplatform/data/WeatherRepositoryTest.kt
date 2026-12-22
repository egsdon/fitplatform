package io.fitplatform.data

import io.fitplatform.data.repository.WeatherRepositoryImpl
import io.fitplatform.domain.Place
import io.fitplatform.domain.WeatherKind
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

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
