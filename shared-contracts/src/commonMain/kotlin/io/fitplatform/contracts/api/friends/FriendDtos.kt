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
    val rival: RivalDto? = null,
    /** Whether friends see your runs. */
    val sharesRuns: Boolean = false,
    /** The last days' runs of the friends who share them, newest first. */
    val runs: List<FriendRunDto> = emptyList(),
    /** Your own runs of the last days that friends cheered, newest first. */
    val cheers: List<CheeredRunDto> = emptyList(),
    val crew: CrewDto? = null,
    /** Friends' crews with room, while you are in none. */
    val crews: List<CrewChoiceDto> = emptyList(),
)

/** The friend to beat: both sides' points since Monday, and who was ahead in each of the last [WEEKS] finished weeks. */
@Serializable
data class RivalDto(val id: String, val name: String, val points: Int, val yourPoints: Int, val weeksWon: Int, val weeksLost: Int) {
    companion object {
        const val WEEKS = 4
    }
}

/** A friend's run, never with where it was. */
@Serializable
data class FriendRunDto(
    val id: String,
    val name: String,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val utcOffsetS: Int? = null,
    val distanceM: Double? = null,
    val movingS: Double? = null,
    val cheers: Int = 0,
    val cheered: Boolean = false,
)

@Serializable
data class CheeredRunDto(
    val id: String,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val utcOffsetS: Int? = null,
    val distanceM: Double? = null,
    val names: List<String>,
)

/** A crew's week: the goal comes from what its runners usually run, so everyone's part counts. */
@Serializable
data class CrewDto(val id: String, val name: String, val goalM: Double, val doneM: Double, val members: List<CrewMemberDto>) {
    companion object {
        const val MAX_NAME = 30
        const val MOST = 8
    }
}

@Serializable
data class CrewMemberDto(val name: String, val doneM: Double, val you: Boolean = false)

@Serializable
data class CrewChoiceDto(val id: String, val name: String, val runners: Int)

/** `PUT /friends/rival`: a friend's id, or null for none. */
@Serializable
data class RivalRequest(val id: String? = null)

/** `PUT /friends/sharing`. */
@Serializable
data class RunSharingRequest(val sharing: Boolean)

/** `PUT /friends/runs/{id}/cheer`. */
@Serializable
data class CheerRequest(val on: Boolean)

/** `POST /friends/crew`: starts one. */
@Serializable
data class NewCrewRequest(val name: String)

/** `PUT /friends/crew`: joins a friend's crew, or leaves yours with null. */
@Serializable
data class CrewRequest(val id: String? = null)

/** A code for one person, once. */
@Serializable
data class InviteDto(val code: String, @Serializable(with = IsoInstantSerializer::class) val expiresAt: Instant, val opensAccount: Boolean)

/** `POST /friends`: the code a friend gave you. */
@Serializable
data class AddFriendRequest(val code: String)
