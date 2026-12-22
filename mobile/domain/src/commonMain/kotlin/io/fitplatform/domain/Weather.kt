package io.fitplatform.domain

import kotlin.math.roundToInt
import kotlin.time.Instant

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

interface WeatherRepository {
    /** The weather at [place] now; null when it can't be asked for, such as without internet. */
    suspend fun now(place: Place): Weather?
}

/** What this phone remembers about the sky over the pages. */
interface SkySettings {
    /** Whether the sky moves; still, it saves battery. */
    var living: Boolean

    /** Where the last run with a route started, roughly. */
    var place: Place?

    /** The last weather heard. */
    var weather: Weather?
}
