package io.fitplatform.contracts.api.friends

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** Someone among friends, yourself included. [points] are those of the last 28 days, [weekPoints] those since Monday. */
@Serializable
data class FriendDto(val id: String, val name: String, val points: Int, val weekPoints: Int, val you: Boolean = false)

/** [runners] are you and your friends, most points this week first. */
@Serializable
data class FriendsDto(
    val runners: List<FriendDto> = emptyList(),
    /** Whether your codes also let someone sign up here. */
    val opensAccounts: Boolean = false,
)

/** A code for one person, once. */
@Serializable
data class InviteDto(val code: String, @Serializable(with = IsoInstantSerializer::class) val expiresAt: Instant, val opensAccount: Boolean)

/** `POST /friends`: the code a friend gave you. */
@Serializable
data class AddFriendRequest(val code: String)
