package io.fitplatform.domain

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.LiveAnswerDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.friends.ReplaysDto
import io.fitplatform.contracts.api.friends.SeasonEndDto
import io.fitplatform.contracts.api.friends.WonAwardsDto
import io.fitplatform.contracts.api.news.NewsDto
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.contracts.api.streets.TownPlayDto
import kotlinx.datetime.LocalDate

/** Races against yourself, and the games among friends. */
interface FriendGamesRepository {
    /** Your own run to race, all of it. */
    suspend fun ownGhost(activityId: String): Outcome<GhostDto>

    /** Where your run and those of friends went the same way. */
    suspend fun replays(activityId: String): Outcome<ReplaysDto> = Outcome.Failure(AppError.NotFound)

    /** How far the run being recorded is; brings back what friends shouted since. */
    suspend fun live(update: LiveUpdateRequest): Outcome<LiveAnswerDto>
    suspend fun shout(liveId: String, cheer: LiveCheer): Outcome<FriendsDto>
    suspend fun startRelay(legM: Int): Outcome<FriendsDto>
    suspend fun stopRelay(): Outcome<FriendsDto>
    suspend fun askBet(friendId: String, meters: Int, until: LocalDate): Outcome<FriendsDto>
    suspend fun answerBet(id: String, yes: Boolean): Outcome<FriendsDto>

    /** Whether friends hear about your birthday. */
    suspend fun shareBirthday(on: Boolean): Outcome<FriendsDto> = Outcome.Failure(AppError.NotFound)

    /** Wishes a friend a happy birthday. */
    suspend fun wish(friendId: String): Outcome<FriendsDto> = Outcome.Failure(AppError.NotFound)

    /** You and your friends in the season that ended last. */
    suspend fun season(): Outcome<SeasonEndDto> = Outcome.Failure(AppError.NotFound)

    /** What you won in seasons that are over. */
    suspend fun awards(): Outcome<WonAwardsDto> = Outcome.Failure(AppError.NotFound)
}

/** The segments and the treasure of the town where you run. */
interface TownPlayRepository {
    suspend fun get(): Outcome<TownPlayDto>

    /** A part of your own run, in seconds from its start. */
    suspend fun pick(activityId: String, fromS: Int, toS: Int): Outcome<TownPlayDto>
    suspend fun drop(segmentId: String): Outcome<TownPlayDto>
}

interface PlusRepository {
    suspend fun get(): Outcome<PlusDto>

    /** Bought in the phone's store: the server checks [proof] with it. */
    suspend fun bought(store: PlusStore, proof: String): Outcome<PlusDto>

    /** A month for one of [PlusDto.giveTo]. */
    suspend fun give(friendId: String): Outcome<PlusDto> = Outcome.Failure(AppError.NotFound)
}

/** What everyone is told. Asking says that the app is in front, so nothing in the background asks. */
interface NewsRepository {
    suspend fun get(): Outcome<NewsDto>
}
