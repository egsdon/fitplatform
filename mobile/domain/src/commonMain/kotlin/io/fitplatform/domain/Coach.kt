package io.fitplatform.domain

import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.CoachProposalListDto

interface CoachRepository {
    /** What the coach knows about you, each number with where it came from. Fetched each time; not kept offline. */
    suspend fun snapshot(): Outcome<AthleteSnapshotDto>

    /** The latest proposals, newest first, and whether the coach can review at all. */
    suspend fun proposals(): Outcome<CoachProposalListDto>

    /** The weekly review, now. Its proposal changes nothing until you apply it. */
    suspend fun review(): Outcome<CoachProposalDto>

    suspend fun apply(id: String): Outcome<CoachProposalDto>

    suspend fun dismiss(id: String): Outcome<CoachProposalDto>
}
