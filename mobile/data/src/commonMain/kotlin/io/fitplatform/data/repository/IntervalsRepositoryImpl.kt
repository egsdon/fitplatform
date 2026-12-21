package io.fitplatform.data.repository

import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.Outcome

class IntervalsRepositoryImpl(private val api: FitApi) : IntervalsRepository {
    override suspend fun status(): Outcome<IntervalsDto> = apiCall { api.intervals() }

    override suspend fun connect(apiKey: String): Outcome<IntervalsDto> = apiCall { api.connectIntervals(apiKey) }

    override suspend fun disconnect(): Outcome<Unit> = apiCall { api.disconnectIntervals() }
}
