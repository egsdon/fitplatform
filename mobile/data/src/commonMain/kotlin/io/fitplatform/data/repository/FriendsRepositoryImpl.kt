package io.fitplatform.data.repository

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome

class FriendsRepositoryImpl(private val api: FitApi) : FriendsRepository {
    override suspend fun get(): Outcome<FriendsDto> = apiCall { api.friends() }

    override suspend fun invite(): Outcome<InviteDto> = apiCall { api.invite() }

    override suspend fun add(code: String): Outcome<FriendsDto> = apiCall { api.addFriend(code) }

    override suspend fun remove(id: String): Outcome<FriendsDto> = apiCall { api.removeFriend(id) }
}
