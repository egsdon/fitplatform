package io.fitplatform.contracts.api.safety

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

enum class ReportReason { RUDE, SPAM, FAKE, OTHER }

/** `POST /safety/reports`: tells the people who run the server about someone, or about what they wrote ([comment]). */
@Serializable
data class ReportRequest(val person: String, val comment: String? = null, val reason: ReportReason)

/** Someone you blocked: neither of you sees the other, and you can't become friends. */
@Serializable
data class BlockedDto(val id: String, val name: String)

/** `POST /safety/blocks`. */
@Serializable
data class BlockRequest(val person: String)

/** `GET`, `POST` and `DELETE /safety/link`: the end of the address of your page; null without one. */
@Serializable
data class SafetyLinkDto(val token: String? = null)

/**
 * `POST /safety/run`: how the run is going, for whoever has the link. Where it is ([lat], [lng]) is shown to them only
 * when nothing was heard for a while. [doneAt] ends it.
 */
@Serializable
data class SafetyRunRequest(
    @Serializable(with = IsoInstantSerializer::class) val startedAt: Instant,
    val distanceM: Double,
    val seconds: Int,
    val lat: Double? = null,
    val lng: Double? = null,
    @Serializable(with = IsoInstantSerializer::class) val doneAt: Instant? = null,
)
