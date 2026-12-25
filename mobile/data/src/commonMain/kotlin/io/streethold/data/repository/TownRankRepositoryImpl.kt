package io.streethold.data.repository

import io.streethold.contracts.api.rank.TownRankDto
import io.streethold.data.api.FitApi
import io.streethold.domain.Outcome
import io.streethold.domain.TownRankRepository

class TownRankRepositoryImpl(private val api: FitApi) : TownRankRepository {
    override suspend fun get(): Outcome<TownRankDto> = apiCall { api.townRank() }

    override suspend fun join(on: Boolean): Outcome<TownRankDto> = apiCall { api.joinTownRank(on) }
}
