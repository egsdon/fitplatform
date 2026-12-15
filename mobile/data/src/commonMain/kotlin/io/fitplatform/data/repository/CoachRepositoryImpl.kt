package io.fitplatform.data.repository

import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.CoachProposalListDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.CoachRepository
import io.fitplatform.domain.Outcome

class CoachRepositoryImpl(private val api: FitApi) : CoachRepository {
    override suspend fun snapshot(): Outcome<AthleteSnapshotDto> = apiCall { api.coachSnapshot() }

    override suspend fun proposals(): Outcome<CoachProposalListDto> = apiCall { api.coachProposals() }

    override suspend fun review(): Outcome<CoachProposalDto> = apiCall { api.coachReview() }

    override suspend fun apply(id: String): Outcome<CoachProposalDto> = apiCall { api.applyCoachProposal(id) }

    override suspend fun dismiss(id: String): Outcome<CoachProposalDto> = apiCall { api.dismissCoachProposal(id) }
}
