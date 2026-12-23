package io.fitplatform.contracts.api.streets

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

@Serializable
data class SegmentPlaceDto(val name: String, val seconds: Int, val you: Boolean = false, val id: String = "")

/** A stretch of road and the best time of each runner who plays in town, fastest first. [line] is an encoded polyline. */
@Serializable
data class SegmentDto(
    val id: String,
    /** The street it mostly goes along; null where it has no name. */
    val street: String? = null,
    val line: String,
    val meters: Int,
    val places: List<SegmentPlaceDto> = emptyList(),
    /** You picked it, so you can take it away. */
    val mine: Boolean = false,
) {
    companion object {
        const val MIN_M = 300
        const val MAX_M = 5_000
    }
}

/** `POST /streets/segments`: a part of your own run, in seconds from its start. */
@Serializable
data class SegmentRequest(val activityId: String, val fromS: Int, val toS: Int)

/**
 * This week's hidden spot is somewhere in the circle, which gets smaller every day. Running within [NEAR_M] of it finds it.
 */
@Serializable
data class TreasureDto(
    val lat: Double,
    val lng: Double,
    val radiusM: Int,
    /** The next one is hidden then. */
    @Serializable(with = IsoInstantSerializer::class) val until: Instant,
    /** You found it: then the circle is the spot itself. */
    val found: Boolean = false,
    /** Who found it, the first one first. */
    val finders: List<String> = emptyList(),
    /** You were the first. */
    val first: Boolean = false,
    /** How many weeks you were the first. */
    val trophies: Int = 0,
) {
    companion object {
        const val NEAR_M = 30.0
    }
}

/** The games in your town. The others are those who play for the streets too. */
@Serializable
data class TownPlayDto(
    val town: String? = null,
    /** See [TerritoryDto.sharing]. */
    val sharing: Boolean = false,
    val segments: List<SegmentDto> = emptyList(),
    val treasure: TreasureDto? = null,
)
