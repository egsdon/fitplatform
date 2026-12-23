package io.fitplatform.data.repository

import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.TownRankRepository

class TownRankRepositoryImpl(private val api: FitApi) : TownRankRepository {
    override suspend fun get(): Outcome<TownRankDto> = apiCall { api.townRank() }

    override suspend fun join(on: Boolean): Outcome<TownRankDto> = apiCall { api.joinTownRank(on) }
}
