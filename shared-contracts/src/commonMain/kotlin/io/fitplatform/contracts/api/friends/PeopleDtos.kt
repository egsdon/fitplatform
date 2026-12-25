package io.fitplatform.contracts.api.friends

import kotlinx.serialization.Serializable

/** Who sees someone's runs, points and lists. */
@Serializable
enum class Audience {
    /** Anyone here. */
    EVERYONE,
    /** Those who follow. */
    FOLLOWERS,
    /** Followers see the points and lists, nobody the runs. */
    ME,
}

/** Who may start to follow someone. */
@Serializable
enum class FollowRule {
    ANYONE,
    /** Each waits for a yes. */
    ASK,
    /** Nobody new; the followers there are stay, and so do invites. */
    NOBODY,
}

@Serializable
enum class FollowState { NONE, ASKED, FOLLOWING }

/** Someone in a list. Two who follow each other are friends. */
@Serializable
data class PersonRowDto(
    val id: String,
    val name: String,
    val you: Boolean = false,
    /** What you are to them. */
    val follow: FollowState = FollowState.NONE,
    /** They follow you. */
    val followsYou: Boolean = false,
    /** Changes with every new picture; null without one, or when they keep it to themselves. */
    val photo: String? = null,
    /** Null for whoever has not chosen one. */
    val username: String? = null,
)

@Serializable
data class PeopleDto(
    val people: List<PersonRowDto> = emptyList(),
    /** On `GET /people/requests`: who followed you by themselves in the last [NEW_DAYS] days, the latest first. */
    val newFollowers: List<PersonRowDto> = emptyList(),
) {
    companion object {
        /** Fewer letters are too little to look for. */
        const val MIN_NAME = 2
        const val MAX_NAME = 60
        const val NEW_DAYS = 14
    }
}

/** Someone's page. [open]: whether you may see more than the name and the counts. */
@Serializable
data class PersonDto(
    val person: PersonRowDto,
    /** They asked to follow you, and wait for your answer. */
    val asksYou: Boolean = false,
    val followers: Int = 0,
    val following: Int = 0,
    val open: Boolean = false,
    /** Whether they take new followers. */
    val canFollow: Boolean = true,
    /** Those of the last 28 days. */
    val points: Int? = null,
    /** Those the rank goes by, which stays until a week without running. */
    val held: Int? = points,
    /** The last weeks' runs, newest first; none on your own page. */
    val runs: List<FriendRunDto> = emptyList(),
)

/** `GET` and `PUT /people/privacy`. */
@Serializable
data class PrivacyDto(
    val runs: Audience,
    /** Whether others find you by your name. */
    val findable: Boolean,
    /** Whether others see your picture; null leaves it as it is. */
    val photo: Boolean? = null,
    /** Who may follow you; null leaves it as it is. */
    val follow: FollowRule? = null,
)
