package io.streethold.domain

import io.streethold.contracts.api.friends.FriendsDto
import io.streethold.contracts.api.friends.GhostDto
import io.streethold.contracts.api.friends.LiveAnswerDto
import io.streethold.contracts.api.friends.LiveCheer
import io.streethold.contracts.api.friends.LiveUpdateRequest
import io.streethold.contracts.api.friends.NoticesDto
import io.streethold.contracts.api.friends.ReplaysDto
import io.streethold.contracts.api.news.NewsDto
import io.streethold.contracts.api.plus.PlusDto
import io.streethold.contracts.api.plus.PlusStore
import kotlin.time.Instant

/** Races against yourself and friends, and those out running now. */
interface FriendGamesRepository {
    /** Your own run to race, all of it. */
    suspend fun ownGhost(activityId: String): Outcome<GhostDto>

    /** Where your run and those of friends went the same way. */
    suspend fun replays(activityId: String): Outcome<ReplaysDto> = Outcome.Failure(AppError.NotFound)

    /** How far the run being recorded is; brings back what friends shouted since. */
    suspend fun live(update: LiveUpdateRequest): Outcome<LiveAnswerDto>
    suspend fun shout(liveId: String, cheer: LiveCheer): Outcome<FriendsDto>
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

    /** What others did that concerns you, the newest first. */
    suspend fun notices(): Outcome<NoticesDto> = Outcome.Failure(AppError.NotFound)

    /** Those up to [until] were looked at. */
    suspend fun noticesSeen(until: Instant): Outcome<Unit> = Outcome.Failure(AppError.NotFound)
}
