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
