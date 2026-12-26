package io.streethold.data.repository

import io.streethold.contracts.api.friends.LiveCheer
import io.streethold.contracts.api.friends.LiveUpdateRequest
import io.streethold.contracts.api.plus.PlusPurchaseRequest
import io.streethold.contracts.api.plus.PlusStore
import io.streethold.data.api.FitApi
import io.streethold.domain.FriendGamesRepository
import io.streethold.domain.NewsRepository
import io.streethold.domain.PlusRepository
import kotlin.time.Instant

class FriendGamesRepositoryImpl(private val api: FitApi) : FriendGamesRepository {
    override suspend fun ownGhost(activityId: String) = apiCall { api.ownGhost(activityId) }

    override suspend fun replays(activityId: String) = apiCall { api.replays(activityId) }

    override suspend fun live(update: LiveUpdateRequest) = apiCall { api.live(update) }

    override suspend fun shout(liveId: String, cheer: LiveCheer) = apiCall { api.shout(liveId, cheer) }

}

class PlusRepositoryImpl(private val api: FitApi) : PlusRepository {
    override suspend fun get() = apiCall { api.plus() }

    override suspend fun bought(store: PlusStore, proof: String) = apiCall { api.bought(PlusPurchaseRequest(store, proof)) }

    override suspend fun give(friendId: String) = apiCall { api.givePlus(friendId) }
}

class NewsRepositoryImpl(private val api: FitApi) : NewsRepository {
    override suspend fun get() = apiCall { api.news() }

    override suspend fun notices() = apiCall { api.notices() }

    override suspend fun noticesSeen(until: Instant) = apiCall { api.noticesSeen(until) }
}
