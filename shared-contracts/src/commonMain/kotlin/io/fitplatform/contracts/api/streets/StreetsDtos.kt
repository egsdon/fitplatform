package io.fitplatform.contracts.api.streets

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

enum class StreetsStatus {
    /** No run outside yet, so no town. */
    NO_RUNS,

    /** The town's streets are being looked up; ask again in a minute. */
    LOOKING,
    READY,
}

/** A run, the metres of street it was the first to go along, and the streets it finished. */
@Serializable
data class StreetRunDto(val activityId: String, @Serializable(with = IsoInstantSerializer::class) val startAt: Instant, val newM: Int, val newStreets: Int = 0)

/** A loop from where you usually start: [meters] long, [newM] of it along streets not run yet. [line] is an encoded polyline. */
@Serializable
data class StreetRouteDto(val meters: Int, val newM: Int, val line: String)

/** Best first; empty when the town's streets aren't here or none of them make a loop that long. */
@Serializable
data class StreetRoutesDto(val routes: List<StreetRouteDto> = emptyList()) {
    companion object {
        const val MIN_METERS = 2_000
        const val MAX_METERS = 30_000
    }
}

/**
 * The streets of the town where you run most, and which of them your runs went along. CALCULATED from the recorded
 * GPS and OpenStreetMap's streets. A street with a name is run once most of it is: [streetsRan] of [streets]. [ran] and [left] are encoded polylines (precision 5).
 */
@Serializable
data class TownStreetsDto(
    val status: StreetsStatus,
    val town: String? = null,
    val totalM: Int = 0,
    val ranM: Int = 0,
    val streets: Int = 0,
    val streetsRan: Int = 0,
    val ran: List<String> = emptyList(),
    val left: List<String> = emptyList(),
    /** Newest first; only those with something new. */
    val runs: List<StreetRunDto> = emptyList(),
)
