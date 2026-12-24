package io.fitplatform.contracts.api.streets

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

/** The games in your town. The others are those who play for the streets too. */
@Serializable
data class TownPlayDto(
    val town: String? = null,
    /** See [TerritoryDto.sharing]. */
    val sharing: Boolean = false,
    val segments: List<SegmentDto> = emptyList(),
)
