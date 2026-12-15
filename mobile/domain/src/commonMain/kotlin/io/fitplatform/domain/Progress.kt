package io.fitplatform.domain

import io.fitplatform.contracts.api.progress.ProgressDto

interface ProgressRepository {
    /** Your progress over [weeks] weeks (12, 26 or 52), from the server each time; not kept offline. */
    suspend fun progress(weeks: Int): Outcome<ProgressDto>
}
