package io.fitplatform.domain

import io.fitplatform.contracts.api.activity.SourcedValue
import io.fitplatform.contracts.api.activity.Sport
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/** One activity as shown in the list. Values the device didn't record are null. */
data class ActivitySummary(
    val id: String,
    val sport: Sport,
    val subSport: String?,
    val name: String,
    val startAt: Instant,
    /** The recording device's offset from UTC at the start; null when the file had no local time. */
    val utcOffsetS: Int?,
    val elapsedS: Double?,
    val movingS: Double?,
    val distanceM: Double?,
    val avgSpeedMps: Double?,
    val avgHr: Int?,
    val totalAscentM: Double?,
    val trainingLoad: SourcedValue?,
    /** Encoded polyline of the simplified route; null without GPS. */
    val polyline: String?,
)

data class ImportProblem(val fileName: String, val message: String)

data class ImportSummary(
    val imported: Int,
    val duplicates: Int,
    val failed: Int,
    /** Non-FIT files found in a ZIP. */
    val skipped: Int,
    val problems: List<ImportProblem>,
)

interface ActivityRepository {
    /** Cached activities of the signed-in user, newest first; [sport] null means all. */
    fun observe(sport: Sport? = null): Flow<List<ActivitySummary>>

    /** Sports that occur in the cache, for filter chips. */
    fun observeSports(): Flow<Set<Sport>>

    /** Pulls changes since the last sync into the cache. Returns how many changes were applied. */
    suspend fun sync(): Outcome<Int>

    /** Uploads a FIT file or a ZIP of them, then syncs so new activities appear. */
    suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary>
}
