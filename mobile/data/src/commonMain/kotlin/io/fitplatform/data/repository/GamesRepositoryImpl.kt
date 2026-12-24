package io.fitplatform.data.repository

import io.fitplatform.contracts.api.friends.BetRequest
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.plus.PlusPurchaseRequest
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.contracts.api.streets.SegmentRequest
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.NewsRepository
import io.fitplatform.domain.PlusRepository
import io.fitplatform.domain.TownPlayRepository
import kotlinx.datetime.LocalDate

class FriendGamesRepositoryImpl(private val api: FitApi) : FriendGamesRepository {
    override suspend fun ownGhost(activityId: String) = apiCall { api.ownGhost(activityId) }

    override suspend fun replays(activityId: String) = apiCall { api.replays(activityId) }

    override suspend fun live(update: LiveUpdateRequest) = apiCall { api.live(update) }

    override suspend fun shout(liveId: String, cheer: LiveCheer) = apiCall { api.shout(liveId, cheer) }

    override suspend fun startRelay(legM: Int) = apiCall { api.startRelay(legM) }

    override suspend fun stopRelay() = apiCall { api.stopRelay() }

    override suspend fun shareBirthday(on: Boolean) = apiCall { api.shareBirthday(on) }

    override suspend fun wish(friendId: String) = apiCall { api.wish(friendId) }

    override suspend fun awards() = apiCall { api.awards() }

    override suspend fun season() = apiCall { api.season() }

    override suspend fun askBet(friendId: String, meters: Int, until: LocalDate) = apiCall { api.askBet(BetRequest(friendId, meters, until)) }

    override suspend fun answerBet(id: String, yes: Boolean) = apiCall { api.answerBet(id, yes) }
}

class TownPlayRepositoryImpl(private val api: FitApi) : TownPlayRepository {
    override suspend fun get() = apiCall { api.townPlay() }

    override suspend fun pick(activityId: String, fromS: Int, toS: Int) = apiCall { api.pickSegment(SegmentRequest(activityId, fromS, toS)) }

    override suspend fun drop(segmentId: String) = apiCall { api.dropSegment(segmentId) }
}

class PlusRepositoryImpl(private val api: FitApi) : PlusRepository {
    override suspend fun get() = apiCall { api.plus() }

    override suspend fun bought(store: PlusStore, proof: String) = apiCall { api.bought(PlusPurchaseRequest(store, proof)) }

    override suspend fun give(friendId: String) = apiCall { api.givePlus(friendId) }
}

class NewsRepositoryImpl(private val api: FitApi) : NewsRepository {
    override suspend fun get() = apiCall { api.news() }
}
