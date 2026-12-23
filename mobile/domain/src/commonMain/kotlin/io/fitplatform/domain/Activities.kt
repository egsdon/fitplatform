package io.fitplatform.domain

import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.TrainingEffectDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.BestEffortDto
import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.activity.SourcedValue
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
    val source: ActivitySource = ActivitySource.FIT_UPLOAD,
    /** The device that recorded it, when the file or Garmin names one: screens show it with the activity. */
    val device: DeviceDto? = null,
    /** Your own words about it. */
    val note: String? = null,
    /** Your photos of it, by id: [ActivityStoryRepository.photo]. */
    val photos: List<String> = emptyList(),
    /** Nobody else sees it. */
    val hidden: Boolean = false,
)

/** What you add to an activity yourself. Each change shows in [ActivityRepository]'s lists at once. */
interface ActivityStoryRepository {
    /** One that wasn't recorded, as you tell it. */
    suspend fun add(activity: NewActivityRequest): Outcome<ActivitySummary>

    /** A null or blank [note] takes it away; [hidden] null leaves it as it is. */
    suspend fun change(id: String, name: String, note: String?, hidden: Boolean? = null): Outcome<ActivitySummary>

    suspend fun addPhoto(id: String, jpeg: ByteArray): Outcome<ActivitySummary>

    /** Gone for good, with its photos; a watch's doesn't come back with the next sync. */
    suspend fun delete(id: String): Outcome<Unit> = Outcome.Failure(AppError.NotFound)

    suspend fun removePhoto(id: String, photo: String): Outcome<ActivitySummary>

    /** Saved on this phone once it was shown; null when it can't be had now. */
    suspend fun photo(id: String, photo: String): ByteArray?
}

/** Recorded on a Garmin device or sent by Garmin: what shows it names the device, and what is derived from it says so. */
val ActivitySummary.garminSourced: Boolean get() = io.fitplatform.contracts.api.activity.garminSourced(source, device)

/**
 * Everything the detail screen shows besides the charts. Laps are as the watch recorded them; splits and
 * best efforts are calculated by the server from the recorded samples. Values the device didn't record are null.
 */
data class ActivityDetail(
    val summary: ActivitySummary,
    /** Elapsed time minus the periods the watch was paused. */
    val timerS: Double?,
    val maxSpeedMps: Double?,
    val maxHr: Int?,
    val avgCadence: Double?,
    val maxCadence: Double?,
    val cadenceUnit: CadenceUnit?,
    val avgPower: Int?,
    val maxPower: Int?,
    val totalDescentM: Double?,
    val calories: Int?,
    /** The watch's own training load, next to the calculated one in [ActivitySummary.trainingLoad]. */
    val deviceTrainingLoad: SourcedValue?,
    val device: DeviceDto?,
    val laps: List<LapDto>,
    val splitsKm: List<SplitDto>,
    val splitsMile: List<SplitDto>,
    val bestEfforts: List<BestEffortDto>,
    /** The shoe it was done in, when set. */
    val shoe: ActivityShoeDto? = null,
    /** Garmin's own training effect; null when Garmin had none. */
    val trainingEffect: TrainingEffectDto? = null,
)

/**
 * Time-aligned samples for charts: every series has the same length as [StreamMetric.TIME_OFFSET].
 * A null is a moment the device recorded nothing; it is drawn as a gap, never filled in.
 */
data class ActivityStreams(
    val originalSampleCount: Int,
    val cadenceUnit: CadenceUnit?,
    val series: Map<StreamMetric, List<Double?>>,
) {
    operator fun get(metric: StreamMetric): List<Double?>? = series[metric]
}

/** What the detail screen shows; [streams] is null when the activity has no samples (e.g. a manual entry). */
data class ActivityDetailBundle(val detail: ActivityDetail, val streams: ActivityStreams?)

data class ImportProblem(val fileName: String, val message: String)

data class ImportSummary(
    val imported: Int,
    val duplicates: Int,
    val failed: Int,
    /** Non-FIT files found in a ZIP. */
    val skipped: Int,
    val problems: List<ImportProblem>,
    /** The activities the files are now, also those that were there already. */
    val ids: List<String> = emptyList(),
)

interface ActivityRepository {
    /** Cached activities of the signed-in user, newest first; [sport] null means all. */
    fun observe(sport: Sport? = null): Flow<List<ActivitySummary>>

    /** The newest [limit] of them, for a list that asks for more as it is scrolled. */
    fun observeLatest(sport: Sport?, limit: Int): Flow<List<ActivitySummary>> = observe(sport).map { it.take(limit) }

    /** Sports that occur in the cache, for filter chips. */
    fun observeSports(): Flow<Set<Sport>>

    /** Pulls changes since the last sync into the cache. Returns how many changes were applied. */
    suspend fun sync(): Outcome<Int>

    /**
     * Asks the server to look for new activities at Garmin, which can take some seconds, then syncs. True when
     * something new came in; false also when Garmin isn't connected or can't be asked, which its status says.
     */
    suspend fun fetchFromGarmin(): Boolean

    /** Uploads a FIT file or a ZIP of them, then syncs so new activities appear. */
    suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary>

    /** The list entry saved on this device, or null. */
    suspend fun cachedSummary(id: String): ActivitySummary?

    /** The detail saved on this device by an earlier [refreshDetail], or null if it was never opened online. */
    suspend fun cachedDetail(id: String): ActivityDetailBundle?

    /**
     * Fetches the detail and chart samples and saves them for offline use. [AppError.NotFound] means the
     * activity was deleted (for example on another device); it is then removed from this device too.
     */
    suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle>
}
