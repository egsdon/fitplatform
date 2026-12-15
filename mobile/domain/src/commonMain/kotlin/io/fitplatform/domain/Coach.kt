package io.fitplatform.domain

import io.fitplatform.contracts.api.coach.AthleteSnapshotDto

interface CoachRepository {
    /** What the coach knows about you, each number with where it came from. Fetched each time; not kept offline. */
    suspend fun snapshot(): Outcome<AthleteSnapshotDto>
}
