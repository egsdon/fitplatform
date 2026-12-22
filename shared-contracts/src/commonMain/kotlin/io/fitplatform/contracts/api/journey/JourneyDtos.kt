package io.fitplatform.contracts.api.journey

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** A town or city, from GeoNames. [country] is its name in English. */
@Serializable
data class CityDto(val id: String, val name: String, val country: String, val lat: Double, val lng: Double)

@Serializable
data class CitiesDto(val cities: List<CityDto>)

/** A town on the way, [meters] along the road from the start. */
@Serializable
data class JourneyStopDto(val name: String, val country: String, val lat: Double, val lng: Double, val meters: Int)

/**
 * A real road from the town where you run to a city you picked, walked with the distance of your runs since [startsAt].
 * [route] is the road as an encoded polyline (precision 5), simplified; [meters] its length. The last of [stops] is
 * the destination.
 */
@Serializable
data class JourneyDto(
    val id: String,
    val from: String,
    val to: String,
    @Serializable(with = IsoInstantSerializer::class)
    val startsAt: Instant,
    val meters: Int,
    val route: String,
    val stops: List<JourneyStopDto>,
)

/** Newest first: the one under way, and those that arrived. */
@Serializable
data class JourneysDto(val journeys: List<JourneyDto>)

@Serializable
data class NewJourneyRequest(val cityId: String)

/** A letter to yourself on race day. [text] is only there once [opensOn] has come, in your time zone. */
@Serializable
data class LetterDto(@Serializable(with = IsoInstantSerializer::class) val writtenAt: Instant, val opensOn: LocalDate, val text: String? = null)

/** The plan's letter; null when none was written. */
@Serializable
data class PlanLetterDto(val letter: LetterDto? = null)

@Serializable
data class NewLetterRequest(val text: String) {
    companion object {
        const val MAX_TEXT = 4000
    }
}
