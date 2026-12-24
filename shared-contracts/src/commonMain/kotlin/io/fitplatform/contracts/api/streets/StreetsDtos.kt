package io.fitplatform.contracts.api.streets

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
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

/** A street on a route, from [fromM] metres along it until the next one; null when it has no name. */
@Serializable
data class RouteStreetDto(val fromM: Int, val name: String? = null)

/** A loop from where you usually start: [meters] long, [newM] of it along streets not run yet. [line] is an encoded polyline. */
@Serializable
data class StreetRouteDto(
    val meters: Int,
    val newM: Int,
    val line: String,
    /** The streets of [TerritoryDto.loose] that aren't loose any more once this is run, what would go first first. */
    val saves: List<String> = emptyList(),
    /** Every street it goes along, in order. */
    val streets: List<RouteStreetDto> = emptyList(),
)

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

/**
 * A street of yours that goes: in [daysLeft] days, today not counted, unless you run it again, or with the next run of
 * [threat]. [lat] and [lng] are on it, where it is nearest to where you usually start.
 */
@Serializable
data class LooseStreetDto(val name: String, val daysLeft: Int, val threat: String? = null, val lat: Double, val lng: Double, /** Encoded polylines. */ val lines: List<String> = emptyList())

/** One street of your town: [lines] are encoded polylines. Of others it tells only how many runs decide it, never their days. */
@Serializable
data class StreetDto(
    val name: String,
    val lines: List<String>,
    val meters: Int,
    /** How many days ago you ran along it, up to [TerritoryDto.DAYS], the latest first. */
    val days: List<Int> = emptyList(),
    val yours: Boolean = false,
    /** Yours for so many more days, today not counted; null when it isn't. */
    val daysLeft: Int? = null,
    /** Who has it, when you don't, with their [StreetOwnerDto.slot]. */
    val owner: String? = null,
    val slot: Int? = null,
    /** On how many more days you have to run it to have it; 0 when it is yours. */
    val needs: Int = 0,
    /** Who could have it soonest when it is yours, and on how many days they have to run it. */
    val rival: String? = null,
    val rivalNeeds: Int? = null,
) {
    companion object {
        /** So much of a street in one day is running it; of a short one, half. */
        const val RAN_M = 50
    }
}

/** A street a run made yours. [from]: who had it; null when it was nobody's. */
@Serializable
data class TakenStreetDto(val name: String, val meters: Int, val from: String? = null)

/**
 * What a run of yours did for your streets: those it [took], the longest first, and those it [saved], which would have
 * gone soon. Both are empty for a run more than [TerritoryNewsDto.DAYS] days ago.
 */
@Serializable
data class RunStreetsDto(val took: List<TakenStreetDto> = emptyList(), val saved: List<String> = emptyList())

/** Another runner in your town, and the streets they hold. */
@Serializable
data class StreetOwnerDto(
    val name: String,
    val heldM: Int,
    val held: List<String> = emptyList(),
    /** How many of [TerritoryDto.areas] are theirs. */
    val areas: Int = 0,
    /** Which of the players they are, from 0: it stays theirs, so that they keep a colour. */
    val slot: Int = 0,
)

/** A street with a name that [owner] holds: yours once you ran it on [days] more days, if they don't. */
@Serializable
data class StreetToTakeDto(val name: String, val owner: String, val days: Int)

/** A street with a name, most of it in an area. */
@Serializable
data class AreaStreetDto(
    val name: String,
    /** Whose most of it is: yours, or [owner] in [TerritoryDto.others]; neither when it is nobody's. */
    val yours: Boolean = false,
    val owner: Int? = null,
    /** On how many more days you have to run it to have it; 0 for yours. */
    val days: Int = 0,
    /** Yours for so many more days, today not counted; null when it isn't. */
    val daysLeft: Int? = null,
    /** One more run and this one has it. */
    val threat: String? = null,
) {
    /** Yours, and lost within days or to someone one run away. */
    val atRisk: Boolean get() = yours && (threat != null || daysLeft.let { it != null && it < AreaDto.SOON })
}

/** A part of the town. It belongs to who holds the most street in it, [MIN_M] at least. */
@Serializable
data class AreaDto(
    val id: String,
    /** The longest street in it that has a name. */
    val name: String? = null,
    /** Its edge, an encoded polyline that ends where it starts. */
    val line: String,
    val totalM: Int,
    val yoursM: Int = 0,
    val yours: Boolean = false,
    /** Whose it is, in [TerritoryDto.others]; null when it is yours or nobody's. */
    val owner: Int? = null,
    /** What the one it belongs to holds in it. */
    val heldM: Int = 0,
    /** It is yours, and a street in it goes within [SOON] days or with someone's next run. */
    val atRisk: Boolean = false,
    /** The longest first. */
    val streets: List<AreaStreetDto> = emptyList(),
) {
    companion object {
        const val MIN_M = 200
        const val SOON = 3
    }
}

/** `PUT /streets/sharing`: whether you play against the other runners in your town. */
@Serializable
data class StreetSharingRequest(val sharing: Boolean)

/** An area a run won. [from]: who had it before; null when it was nobody's. */
@Serializable
data class WonAreaDto(val id: String, val name: String? = null, val from: String? = null)

/**
 * Areas that changed hands with one run of the last [DAYS] days. Yours has its [runId], and every area it won; someone
 * else's has their name in [by], and only what they took from you. Only the day is told, never the hour.
 */
@Serializable
data class TerritoryNewsDto(val day: LocalDate, val by: String? = null, val runId: String? = null, val areas: List<WonAreaDto>) {
    companion object {
        const val DAYS = 7
        const val MOST = 20
    }
}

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
    /** Yours, and gone within [AreaDto.SOON] days or with someone's next run: what goes first first. */
    val loose: List<LooseStreetDto> = emptyList(),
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
    val areas: List<AreaDto> = emptyList(),
    /** Newest first. */
    val news: List<TerritoryNewsDto> = emptyList(),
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
