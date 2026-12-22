package io.fitplatform.shared

import io.fitplatform.designsystem.SkyWeather
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.DayWeather
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.Place
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.Weather
import io.fitplatform.domain.WeatherKind
import io.fitplatform.domain.WeatherRepository
import io.fitplatform.shared.sky.RunHour
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.sky.SunTimes
import io.fitplatform.shared.sky.startPlace
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SkyTest {
    private fun near(expected: Double, got: Float) = assertTrue(abs(expected - got) < 0.12, "expected $expected, got $got")

    @Test
    fun `the sun rises and sets when it does`() {
        // Berlin at midwinter, 8:15 and 15:54.
        SunTimes.of(LocalDateTime(2026, 12, 21, 12, 0), 52.52, 13.405, 1.0).let { (rise, set) ->
            near(8.25, rise)
            near(15.9, set)
        }
        // London at midsummer, 4:43 and 21:21.
        SunTimes.of(LocalDateTime(2026, 6, 21, 12, 0), 51.507, -0.128, 1.0).let { (rise, set) ->
            near(4.72, rise)
            near(21.35, set)
        }
        // Where it never sets, or never rises, there is still a day and a night.
        for (month in listOf(6, 12)) SunTimes.of(LocalDateTime(2026, month, 21, 12, 0), 78.0, 15.6, 1.0).let { (rise, set) -> assertTrue(set - rise in 0.9f..23.1f) }
    }

    @Test
    fun `the moon has its real phase`() {
        // Full on 24 December 2026 at 1:28 UTC, new on 9 December 2026 at 0:52.
        assertEquals(0.5f, SunTimes.moonAge(Instant.parse("2026-12-24T01:28:00Z")), 0.02f)
        val new = SunTimes.moonAge(Instant.parse("2026-12-09T00:52:00Z"))
        assertTrue(new < 0.02f || new > 0.98f, "$new")
    }

    @Test
    fun `away from where someone runs the clock decides`() {
        val noonInTokyo = Instant.parse("2026-12-22T03:00:00Z")
        val sky = SunTimes.sky(noonInTokyo, TimeZone.of("Asia/Tokyo"), Place.around(52.5, 13.4))
        assertEquals(12f, sky.hour)
        assertTrue(sky.sunrise < 9 && sky.sunset > 15, "$sky")
    }

    private class Saved(override var living: Boolean = true, override var place: Place? = null, override var weather: Weather? = null, override var forecast: Forecast? = null) : SkySettings

    private class Service(var answer: ((Place) -> Weather?) = { null }) : WeatherRepository {
        val asked = mutableListOf<Place>()
        val askedHours = mutableListOf<Place>()
        var hours: ((Place) -> Forecast?) = { null }
        override suspend fun hours(place: Place): Forecast? {
            askedHours += place
            return hours.invoke(place)
        }
        override suspend fun day(place: Place, date: LocalDate): DayWeather? = null
        override suspend fun now(place: Place): Weather? {
            asked += place
            return answer(place)
        }
    }

    private class Runs(val list: MutableStateFlow<List<ActivitySummary>>) : ActivityRepository {
        override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = list
        override fun observeSports(): Flow<Set<Sport>> = flowOf(emptySet())
        override suspend fun sync(): Outcome<Int> = error("not asked for")
        override suspend fun fetchFromGarmin() = false
        override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> = error("not asked for")
        override suspend fun cachedSummary(id: String): ActivitySummary? = null
        override suspend fun cachedDetail(id: String): ActivityDetailBundle? = null
        override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> = error("not asked for")
    }

    private fun run(polyline: String?) = ActivitySummary(
        "a", Sport.RUNNING, null, "Run", Instant.parse("2026-12-20T15:00:00Z"), 3600, 1800.0, 1800.0, 5000.0, 2.8, 150, 20.0, null, polyline,
    )

    // Google's own example: (38.5, -120.2), (40.7, -120.95), (43.252, -126.453).
    private val route = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"

    @Test
    fun `a run's place is where it started`() {
        assertEquals(Place(385, -1202), run(route).startPlace())
        assertNull(run(null).startPlace())
        assertNull(run("").startPlace())
    }

    @Test
    fun `the weather is asked for where the last run was and at most every half hour`() = runTest {
        var time = Instant.parse("2026-12-22T20:00:00Z")
        val clock = object : Clock { override fun now() = time }
        val saved = Saved()
        val service = Service { Weather(it, WeatherKind.RAIN, 8.4, time) }
        val model = SkyModel(saved, service, Runs(MutableStateFlow(listOf(run(null), run(route)))), clock) { TimeZone.of("America/Los_Angeles") }
        assertEquals(SkyWeather.CLEAR, model.now.value.weather)
        assertNull(model.temperature.value)
        val job = backgroundScope.launchFollow(model)
        runCurrent()
        assertEquals(listOf(Place(385, -1202)), service.asked)
        assertEquals(SkyWeather.RAIN, model.now.value.weather)
        assertEquals(8.4, model.temperature.value)
        repeat(29) { time += kotlin.time.Duration.parse("1m"); advanceTimeBy(60_000); runCurrent() }
        assertEquals(1, service.asked.size)
        repeat(3) { time += kotlin.time.Duration.parse("1m"); advanceTimeBy(60_000); runCurrent() }
        assertEquals(2, service.asked.size)
        // No answer any more: what was heard is shown for two hours, then nothing is claimed.
        service.answer = { null }
        time += kotlin.time.Duration.parse("3h")
        advanceTimeBy(60_000)
        runCurrent()
        assertNull(model.temperature.value)
        assertEquals(SkyWeather.CLEAR, model.now.value.weather)
        job.cancel()
        model.forget()
        assertNull(saved.place)
        assertNull(saved.weather)
    }

    @Test
    fun `the forecast is asked for every hour and another hour's sky is only looked at`() = runTest {
        var time = Instant.parse("2026-12-22T20:00:00Z")
        val clock = object : Clock { override fun now() = time }
        val saved = Saved()
        val service = Service()
        val at = Instant.parse("2026-12-22T23:00:00Z")
        val rain = HourWeather(at, WeatherKind.RAIN, 8.0, 7.0, 90, 1.0, 10.0)
        service.hours = { Forecast(it, time, listOf(rain)) }
        var heard = 0
        val model = SkyModel(saved, service, Runs(MutableStateFlow(listOf(run(route)))), clock, { TimeZone.of("America/Los_Angeles") }) { heard++ }
        val job = backgroundScope.launchFollow(model)
        runCurrent()
        assertEquals(1, service.askedHours.size)
        assertEquals(listOf(rain), model.forecast.value?.hours)
        assertEquals(1, heard)
        repeat(12) { time += kotlin.time.Duration.parse("5m"); advanceTimeBy(300_000); runCurrent() }
        assertEquals(1, service.askedHours.size)
        time += kotlin.time.Duration.parse("5m"); advanceTimeBy(300_000); runCurrent()
        assertEquals(2, service.askedHours.size)

        val now = model.now.value
        model.peek(RunHour(at, 15, rain, true, 1.0))
        assertEquals(15f, model.now.value.time.hour)
        assertEquals(SkyWeather.RAIN, model.now.value.weather)
        model.peek(null)
        assertEquals(now, model.now.value)
        job.cancel()
        model.forget()
        assertNull(saved.forecast)
        assertNull(model.forecast.value)
    }

    private fun kotlinx.coroutines.CoroutineScope.launchFollow(model: SkyModel) = launch { model.follow() }
}
