package io.fitplatform.contracts.api.friends

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** What a friend can shout at a runner. The runner's phone has the words. */
enum class LiveCheer { GO, STRONG, FASTER, COFFEE, LEGEND, CHASED }

/** A friend who is out running now: how far and how long, never where. */
@Serializable
data class LiveRunDto(
    val id: String,
    val name: String,
    val distanceM: Double,
    val seconds: Int,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    /** How many cheers you have left for this run. */
    val cheersLeft: Int = 0,
) {
    companion object {
        const val CHEERS = 5
    }
}

/** `POST /friends/live`, every half minute of a run its runner shows. [heard] is the last cheer the phone has. */
@Serializable
data class LiveUpdateRequest(
    @Serializable(with = IsoInstantSerializer::class) val startedAt: Instant,
    val distanceM: Double,
    val seconds: Int,
    val heard: Long = 0,
    val done: Boolean = false,
)

@Serializable
data class LiveHeardDto(val n: Long, val name: String, val cheer: LiveCheer)

@Serializable
data class LiveAnswerDto(val cheers: List<LiveHeardDto> = emptyList())

/** `POST /friends/live/{id}/cheers`. */
@Serializable
data class LiveCheerRequest(val cheer: LiveCheer)

/** One runner's leg; [seconds] once it is run. */
@Serializable
data class RelayLegDto(val name: String, val seconds: Int? = null, val you: Boolean = false)

/**
 * The crew's relay: one after the other, everyone runs [legM]. The baton goes on when a run begun after it came holds that
 * distance; the leg's time is the fastest stretch of it in that run.
 */
@Serializable
data class RelayDto(val legM: Int, val legs: List<RelayLegDto>) {
    /** Who has the baton; -1 once everyone ran. */
    val at: Int get() = legs.indexOfFirst { it.seconds == null }
    val done: Boolean get() = at < 0
    val seconds: Int get() = legs.sumOf { it.seconds ?: 0 }

    companion object {
        val LEGS = listOf(1_000, 5_000, 10_000)
    }
}

/** `POST /friends/crew/relay`: one of [RelayDto.LEGS]. */
@Serializable
data class RelayRequest(val legM: Int)
