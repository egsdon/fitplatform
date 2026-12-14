package io.fitplatform.data.repository

import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.CoachRepository
import io.fitplatform.domain.Outcome

class CoachRepositoryImpl(private val api: FitApi) : CoachRepository {
    override suspend fun snapshot(): Outcome<AthleteSnapshotDto> = apiCall { api.coachSnapshot() }
}
