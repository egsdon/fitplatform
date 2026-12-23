package io.fitplatform.data.repository

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome

class FriendsRepositoryImpl(private val api: FitApi) : FriendsRepository {
    override suspend fun get(): Outcome<FriendsDto> = apiCall { api.friends() }

    override suspend fun invite(): Outcome<InviteDto> = apiCall { api.invite() }

    override suspend fun add(code: String): Outcome<FriendsDto> = apiCall { api.addFriend(code) }

    override suspend fun remove(id: String): Outcome<FriendsDto> = apiCall { api.removeFriend(id) }

    override suspend fun rival(id: String?): Outcome<FriendsDto> = apiCall { api.rival(id) }

    override suspend fun shareRuns(on: Boolean, racing: Boolean?): Outcome<FriendsDto> = apiCall { api.shareRuns(on, racing) }

    override suspend fun say(runId: String, text: String): Outcome<FriendsDto> = apiCall { api.sayUnderRun(runId, text) }

    override suspend fun unsay(commentId: String): Outcome<FriendsDto> = apiCall { api.removeComment(commentId) }

    override suspend fun ghost(runId: String): Outcome<GhostDto> = apiCall { api.ghost(runId) }

    override suspend fun askBattle(crewId: String): Outcome<FriendsDto> = apiCall { api.askBattle(crewId) }

    override suspend fun answerBattle(id: String, yes: Boolean): Outcome<FriendsDto> = apiCall { api.answerBattle(id, yes) }

    override suspend fun cheer(runId: String, on: Boolean): Outcome<FriendsDto> = apiCall { api.cheer(runId, on) }

    override suspend fun startCrew(name: String): Outcome<FriendsDto> = apiCall { api.startCrew(name) }

    override suspend fun crew(id: String?): Outcome<FriendsDto> = apiCall { api.crew(id) }
}
