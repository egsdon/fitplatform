package io.streethold.contracts.api.friends

import io.streethold.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

@Serializable
enum class NoticeKind {
    /** Of your run. */
    LIKE,
    /** Under your run. */
    COMMENT,
    /** The runner wrote under a run you wrote about. */
    REPLY,
    /** They follow you now. */
    FOLLOW,
    /** They want to follow you, and wait for your answer. */
    ASK,
    /** They let you follow them. */
    ACCEPTED,
}

/** Something someone did that concerns you. Gone once it is taken back. */
@Serializable
data class NoticeDto(
    val id: String,
    val kind: NoticeKind,
    val person: PersonRowDto,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    /** The run it is about. */
    val run: String? = null,
    /** What they wrote. */
    val text: String? = null,
    /** Not seen yet. */
    val new: Boolean = false,
)

/** `GET /notices`: the newest first, of the last [DAYS] days. */
@Serializable
data class NoticesDto(val notices: List<NoticeDto> = emptyList()) {
    companion object {
        const val DAYS = 28
        const val MOST = 50
    }
}

/** `PUT /notices`: everything up to [until] was seen. */
@Serializable
data class NoticesSeenRequest(@Serializable(with = IsoInstantSerializer::class) val until: Instant)
