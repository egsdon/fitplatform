package io.fitplatform.contracts.api.rank

import kotlinx.serialization.Serializable

/** A runner in the town's ranking: their [points] of the last 28 days, and those the rank goes by, [held] until a week without running. */
@Serializable
data class TownRunnerDto(val name: String, val points: Int, val you: Boolean = false, val id: String = "", val held: Int = points)

/**
 * The runners of the town where most of your runs start, most points first. [runners] is empty until you join: only those
 * who did are in it, and only they see it. [town] is null without a run outside.
 */
@Serializable
data class TownRankDto(val town: String? = null, val joined: Boolean = false, val runners: List<TownRunnerDto> = emptyList())

/** `PUT /rank/town`: join the town's ranking, or leave it. */
@Serializable
data class TownRankRequest(val joined: Boolean)
