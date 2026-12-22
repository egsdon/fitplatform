package io.fitplatform.shared.sky

import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.SkyNow
import io.fitplatform.designsystem.SkyTime
import io.fitplatform.designsystem.SkyWeather
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.Place
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.SkySettings
import io.fitplatform.domain.Weather
import io.fitplatform.domain.WeatherKind
import io.fitplatform.domain.WeatherRepository
import io.fitplatform.shared.activities.decodePolyline
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.offsetAt
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The sky over the pages: the hour where the reader runs, and the weather there while it is known. */
class SkyModel(
    private val settings: SkySettings,
    private val weather: WeatherRepository,
    private val activities: ActivityRepository,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** Called with each new forecast: the morning reminder tells the best time from it. */
    private val onForecast: suspend () -> Unit = {},
) {
    private val _now = MutableStateFlow(look())
    val now: StateFlow<SkyNow> = _now.asStateFlow()
    private val _temperature = MutableStateFlow(fresh()?.temperatureC)

    /** Outside, in °C; null when it isn't known. */
    val temperature: StateFlow<Double?> = _temperature.asStateFlow()
    private var askedAt = clock.now() - 1.hours

    private val _forecast = MutableStateFlow(settings.forecast?.takeIf { it.place == settings.place })

    /** The coming hours where the reader runs; null while they aren't known. */
    val forecast: StateFlow<Forecast?> = _forecast.asStateFlow()
    private val _usualHour = MutableStateFlow<Int?>(null)

    /** The hour of the day the reader usually runs at. */
    val usualHour: StateFlow<Int?> = _usualHour.asStateFlow()
    private var forecastAskedAt = clock.now() - 1.hours

    /** Another hour's sky to look at instead of now's. */
    private var peeked: RunHour? = null

    init {
        FitColors.show(_now.value.time)
    }

    /** Keeps the sky up to the minute, and the weather to the half hour, for as long as someone is looking. */
    suspend fun follow() = coroutineScope {
        launch {
            activities.observe().map { list -> list.firstNotNullOfOrNull { it.startPlace() } }.filterNotNull().distinctUntilChanged().collect {
                if (it != settings.place) {
                    settings.place = it
                    askedAt = clock.now() - 1.hours
                    forecastAskedAt = askedAt
                    update()
                    updateForecast()
                }
            }
        }
        launch { activities.observe().collect { _usualHour.value = BestTime.usualHour(it, zone()) } }
        launch {
            while (true) {
                updateForecast()
                delay(ASK_AGAIN)
            }
        }
        while (true) {
            update()
            delay(1.minutes)
        }
    }

    /** Asks for the coming hours again when what is known is an hour old. Also from the check in the background. */
    suspend fun updateForecast() {
        val place = settings.place ?: return
        val now = clock.now()
        val last = settings.forecast
        if (last?.place == place && now - last.at in Duration.ZERO..FORECAST_EVERY) return
        if (now - forecastAskedAt in Duration.ZERO..ASK_AGAIN) return
        forecastAskedAt = now
        val new = weather.hours(place) ?: return
        if (settings.place != place) return
        settings.forecast = new
        _forecast.value = new
        onForecast()
    }

    /** Shows the sky as it will be at [hour]; null for now again. */
    fun peek(hour: RunHour?) {
        if (hour == peeked) return
        peeked = hour
        show()
    }

    private suspend fun update() {
        show()
        val place = settings.place ?: return
        val now = clock.now()
        val last = settings.weather
        // An answer is good for half an hour; without one, it is asked for again after five minutes.
        if (last?.place == place && now - last.at in Duration.ZERO..WEATHER_EVERY) return
        if (now - askedAt in Duration.ZERO..ASK_AGAIN) return
        askedAt = now
        settings.weather = weather.now(place) ?: return
        show()
    }

    private fun show() {
        _now.value = look()
        _temperature.value = fresh()?.temperatureC
        FitColors.show(_now.value.time)
    }

    private fun look(): SkyNow = peeked?.let { SkyNow(SunTimes.sky(it.at, zone(), settings.place), it.weather.kind.sky(), settings.living) } ?: SkyNow(SunTimes.sky(clock.now(), zone(), settings.place), fresh().sky(), settings.living)

    /** The last weather, while it still says something about now. */
    private fun fresh(): Weather? = settings.weather?.takeIf { it.place == settings.place && clock.now() - it.at in Duration.ZERO..WEATHER_LASTS }

    fun setLiving(on: Boolean) {
        settings.living = on
        show()
    }

    /** The sky [a] started under: its own hour, over where it was. */
    fun timeOf(a: ActivitySummary): SkyTime =
        SunTimes.sky(a.startAt, a.utcOffsetS?.let { UtcOffset(seconds = it) } ?: zone().offsetAt(a.startAt), a.startPlace() ?: settings.place)

    /** Someone else may sign in next: where this one runs goes. */
    fun forget() {
        settings.place = null
        settings.weather = null
        settings.forecast = null
        _forecast.value = null
        _usualHour.value = null
        peeked = null
        show()
    }

    private companion object {
        val WEATHER_EVERY = 30.minutes
        val WEATHER_LASTS = 2.hours
        val FORECAST_EVERY = 1.hours
        val ASK_AGAIN = 5.minutes
    }
}

private fun Weather?.sky() = this?.kind.sky()

internal fun WeatherKind?.sky() = when (this) {
    WeatherKind.CLOUDS -> SkyWeather.CLOUDS
    WeatherKind.RAIN -> SkyWeather.RAIN
    WeatherKind.SNOW -> SkyWeather.SNOW
    WeatherKind.CLEAR, null -> SkyWeather.CLEAR
}

/** Roughly where it started, read from the first point of its route alone. */
internal fun ActivitySummary.startPlace(): Place? {
    val line = polyline ?: return null
    // A number ends at a character under 0x20 once 63 is taken off; the first point is two of them.
    val first = line.indexOfFirst { it.code - 63 < 0x20 }
    val second = line.asSequence().drop(first + 1).indexOfFirst { it.code - 63 < 0x20 }
    if (first < 0 || second < 0) return null
    return decodePolyline(line.take(first + second + 2)).firstOrNull()?.let { (lat, lon) -> Place.around(lat, lon) }
}
