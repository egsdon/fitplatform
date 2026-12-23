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
data class StreetRunDto(
    val activityId: String,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val newM: Int,
    val newStreets: Int = 0,
    /** How much of the town was run once this run was done: metres, and whole streets. */
    val ranM: Int? = null,
    val streetsRan: Int? = null,
)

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

/** A street that is yours for [daysLeft] more days, today not counted, unless you run it again. */
@Serializable
data class FadingStreetDto(val name: String, val daysLeft: Int)

/** Another runner in your town, and the streets they hold. */
@Serializable
data class StreetOwnerDto(val name: String, val heldM: Int, val held: List<String> = emptyList())

/** A street with a name that [owner] holds: yours once you ran it on [days] more days, if they don't. */
@Serializable
data class StreetToTakeDto(val name: String, val owner: String, val days: Int)

/** `PUT /streets/sharing`: whether you play against the other runners in your town. */
@Serializable
data class StreetSharingRequest(val sharing: Boolean)

/**
 * The streets you keep: one is yours for [DAYS] days after your last run on it. [held] are all of those, [often] the ones
 * run on [OFTEN] days or more in that time; both encoded polylines. [streets]: how many with a name are mostly yours.
 */
@Serializable
data class TerritoryDto(
    val heldM: Int = 0,
    val streets: Int = 0,
    val held: List<String> = emptyList(),
    val often: List<String> = emptyList(),
    /** Yours for at most [SOON] more days, soonest first. */
    val fading: List<FadingStreetDto> = emptyList(),
    /**
     * You play against the others who do: a street belongs to who ran it on the most days, and then to who was there
     * last. They see your name and the streets you hold, never those near where your runs start or end. Off, you see
     * no one and no one sees you.
     */
    val sharing: Boolean = false,
    /** The others in your town, most streets first. */
    val others: List<StreetOwnerDto> = emptyList(),
    /** The names of [streets], while you play. */
    val names: List<String> = emptyList(),
    /** The streets someone else holds the most of, those easiest to take first. */
    val toTake: List<StreetToTakeDto> = emptyList(),
) {
    companion object {
        const val DAYS = 30
        const val OFTEN = 3
        const val SOON = 7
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
    val territory: TerritoryDto? = null,
)
