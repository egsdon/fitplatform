package io.fitplatform.data.repository

import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.plus.PlusPurchaseRequest
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.NewsRepository
import io.fitplatform.domain.PlusRepository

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
}
