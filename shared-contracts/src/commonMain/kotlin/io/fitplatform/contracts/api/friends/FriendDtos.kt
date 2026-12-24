package io.fitplatform.contracts.api.friends

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Someone among friends, yourself included. [points] are those of the last 28 days, [weekPoints] those since Monday. */
@Serializable
data class FriendDto(val id: String, val name: String, val points: Int, val weekPoints: Int, val you: Boolean = false, val badge: SillyBadge? = null, /** Today, for a friend who lets friends know. */ val birthday: Boolean = false, /** You wished them a happy one. */ val wished: Boolean = false, /** See [PersonRowDto.photo]. */ val photo: String? = null, /** The days they ran this week, 1 for Monday to 7; null when they don't share their runs. */ val days: List<Int>? = null)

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
    /** Whether friends can race your runs, which shows them the way: see [GhostDto]. */
    val racing: Boolean = false,
    /** Your own runs of the last days that friends cheered or wrote about, newest first. */
    val cheers: List<CheeredRunDto> = emptyList(),
    val crew: CrewDto? = null,
    /** Friends' crews with room, while you are in none. */
    val crews: List<CrewChoiceDto> = emptyList(),
    /** Your crew against others, the one to look at first. */
    val battles: List<CrewBattleDto> = emptyList(),
    /** Friends' crews yours can ask for a battle. */
    val opponents: List<CrewChoiceDto> = emptyList(),
    /** Friends out running now. */
    val live: List<LiveRunDto> = emptyList(),
    val relay: RelayDto? = null,
    /** Those to answer first, then running, then lately decided. */
    val bets: List<BetDto> = emptyList(),
    /** Whether friends hear about your birthday; null without a birth date. */
    val sharesBirthday: Boolean? = null,
    /** Who wished you a happy birthday, today or yesterday. */
    val wishes: List<String> = emptyList(),
)

/** `PUT /friends/birthday`. */
@Serializable
data class BirthdaySharingRequest(val sharing: Boolean)

/** `GET /friends/season`: the season that ended last, by your clock. [runners] are you and your friends with points in it, the best first. */
@Serializable
data class SeasonEndDto(val start: LocalDate, val runners: List<SeasonRunnerDto> = emptyList(), /** Only with two or more who ran. */ val awards: List<SeasonAwardDto> = emptyList())

/** What friends can win in a season: each goes to one of them. */
enum class SeasonAward {
    /** The most points on any day of it. */
    CHAMPION,
    /** Metres in all. */
    DISTANCE,
    RUNS,
    /** Metres in one run. */
    LONGEST,
    /** Metres climbed in all. */
    CLIMB,
    /** Runs that began before seven. */
    EARLY,
}

@Serializable
data class SeasonAwardDto(val award: SeasonAward, val name: String, val value: Double, val you: Boolean = false)

/** `GET /friends/awards`: what you won in all seasons, the newest first. */
@Serializable
data class WonAwardsDto(val awards: List<WonAwardDto> = emptyList())

@Serializable
data class WonAwardDto(/** The first day of its season. */ val season: LocalDate, val award: SeasonAward, val value: Double)

/** [points] are the most there were on any day of the season, which is what its rank goes by. */
@Serializable
data class SeasonRunnerDto(val name: String, val points: Int, val you: Boolean = false)

/** The friend to beat: both sides' points since Monday, and who was ahead in each of the last [WEEKS] finished weeks. */
@Serializable
data class RivalDto(val id: String, val name: String, val points: Int, val yourPoints: Int, val weeksWon: Int, val weeksLost: Int) {
    companion object {
        const val WEEKS = 4
    }
}

/** The run of someone you follow, never with where it was; only racing it, for friends who allow that, shows the way. */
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
    /** Oldest first: the runner's, yours, and those of people you follow. */
    val comments: List<RunCommentDto> = emptyList(),
    val canRace: Boolean = false,
    /** Whose it is. */
    val by: String = "",
    /** See [PersonRowDto.photo]. */
    val photo: String? = null,
)

/** A few words under a run. Who wrote them, and whose run it is, can take them away. */
@Serializable
data class RunCommentDto(val id: String, val name: String, val text: String, val you: Boolean = false, /** Who wrote it. */ val by: String = "") {
    companion object {
        const val MAX_LENGTH = 140
    }
}

/**
 * A friend's run to race: the way as an encoded polyline, and when they were at each of its points, in seconds from the
 * first, standing still left out. It begins and ends away from where the run did.
 */
@Serializable
data class GhostDto(val runId: String, val name: String, val line: String, val seconds: List<Int>) {
    companion object {
        /** A shorter run has too little left to race. */
        const val LEAST_M = 2_500.0
    }
}

/** A way, an encoded polyline, and when someone was at each of its points, in seconds from the first, standing still left out. */
@Serializable
data class TrackDto(val line: String, val seconds: List<Int>)

/** The longest stretch, [meters], that one of your runs and a friend's have in common, each as it was run. It never reaches where theirs started or ended. */
@Serializable
data class ReplayDto(val runId: String, val name: String, val meters: Int, val yours: TrackDto, val theirs: TrackDto)

/** One for each friend whose runs may be raced, the longest first. */
@Serializable
data class ReplaysDto(val replays: List<ReplayDto> = emptyList()) {
    companion object {
        /** A shorter stretch says little. */
        const val LEAST_M = 1_000
        const val MOST = 5
    }
}

@Serializable
data class CheeredRunDto(
    val id: String,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val utcOffsetS: Int? = null,
    val distanceM: Double? = null,
    /** Who cheered. */
    val names: List<String>,
    val comments: List<RunCommentDto> = emptyList(),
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

enum class CrewBattleState {
    /** Your crew asked and waits for theirs. */
    ASKED,

    /** Their crew asked yours. */
    INVITED,

    /** Both said yes; it begins on Monday. */
    COMING,
    RUNNING,
    DONE,
}

/**
 * A week, Monday to Sunday, against another crew. [share] and [otherShare] are how much of its own goal each has run, 1 for
 * all of it, so that a small crew can beat a large one. The larger share wins, in whole percents, as they are shown.
 */
@Serializable
data class CrewBattleDto(
    val id: String,
    val name: String,
    val state: CrewBattleState,
    val monday: LocalDate? = null,
    val share: Double = 0.0,
    val otherShare: Double = 0.0,
) {
    val percent: Int get() = (share * 100).toInt()
    val otherPercent: Int get() = (otherShare * 100).toInt()
}

/** `POST /friends/crew/battles`: asks a friend's crew. */
@Serializable
data class BattleRequest(val crewId: String)

/** `PUT /friends/crew/battles/{id}`: says yes, or no; whoever asked takes it back with no. */
@Serializable
data class BattleAnswerRequest(val yes: Boolean)

/** `POST /friends/runs/{id}/comments`. */
@Serializable
data class CommentRequest(val text: String)

/** `PUT /friends/rival`: a friend's id, or null for none. */
@Serializable
data class RivalRequest(val id: String? = null)

/** `PUT /friends/sharing`. [racing] stays as it is when left out. */
@Serializable
data class RunSharingRequest(val sharing: Boolean, val racing: Boolean? = null)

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
