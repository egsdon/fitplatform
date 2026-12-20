package io.fitplatform.domain

import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.progress.ProgressDto

interface ProgressRepository {
    /** Your progress over [weeks] weeks as last saved on this device, or null. */
    suspend fun cached(weeks: Int): ProgressDto?

    /** Your progress over [weeks] weeks (12, 26 or 52) from the server, saved for offline use. */
    suspend fun progress(weeks: Int): Outcome<ProgressDto>

    /** Sets the time Garmin predicts for a distance, or takes it away with null. All of them after the change. */
    suspend fun setGarminPrediction(distanceMeters: Double, seconds: Int?): Outcome<List<GarminPredictionDto>>
}

/** Fetches what isn't saved on this device yet but may be wanted without a connection. */
fun interface OfflineCopies {
    /** The newest activities in full, and the Progress tab. Best effort; returns at once while another call does it. */
    suspend fun topUp()
}
