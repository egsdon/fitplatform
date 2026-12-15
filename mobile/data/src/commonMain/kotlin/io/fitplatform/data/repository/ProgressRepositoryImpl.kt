package io.fitplatform.data.repository

import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProgressRepository

class ProgressRepositoryImpl(private val api: FitApi) : ProgressRepository {
    override suspend fun progress(weeks: Int): Outcome<ProgressDto> = apiCall { api.progress(weeks) }
}
