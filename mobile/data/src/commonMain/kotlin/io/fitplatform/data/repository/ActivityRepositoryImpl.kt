package io.fitplatform.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.sync.SyncEntityType
import io.fitplatform.contracts.api.sync.SyncOp
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivityDetailBundle
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ImportProblem
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.map
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

class ActivityRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : ActivityRepository, ActivityStoryRepository {

    private val syncMutex = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = signedInUser(emptyList()) { userId ->
        val query = if (sport == null) {
            db.cachedActivityQueries.selectByUser(userId)
        } else {
            db.cachedActivityQueries.selectByUserAndSport(userId, sport.name)
        }
        query.asFlow().mapToList(io).map { rows -> rows.map { decode(it).toDomain() } }
    }

    override fun observeLatest(sport: Sport?, limit: Int): Flow<List<ActivitySummary>> = signedInUser(emptyList()) { userId ->
        val query = if (sport == null) {
            db.cachedActivityQueries.selectLatest(userId, limit.toLong())
        } else {
            db.cachedActivityQueries.selectLatestOfSport(userId, sport.name, limit.toLong())
        }
        query.asFlow().mapToList(io).map { rows -> rows.map { decode(it).toDomain() } }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSports(): Flow<Set<Sport>> = signedInUser(emptySet()) { userId ->
        db.cachedActivityQueries.selectSports(userId).asFlow().mapToList(io)
            .map { names -> names.mapNotNull { n -> Sport.entries.firstOrNull { it.name == n } }.toSet() }
    }

    override suspend fun sync(): Outcome<Int> = syncMutex.withLock {
        val userId = session.currentUserId ?: return@withLock Outcome.Failure(AppError.SessionExpired)
        var since = withContext(io) { db.syncCursorQueries.selectSince(userId).executeAsOneOrNull() ?: 0L }
        var applied = 0
        while (true) {
            val page = when (val r = apiCall { api.syncChanges(since, PAGE_SIZE) }) {
                is Outcome.Success -> r.value
                is Outcome.Failure -> return@withLock r
            }
            val stillSignedIn = withContext(io) {
                db.transactionWithResult {
                    // A sign-out while the request was in flight already wiped the cache: write nothing.
                    if (session.currentUserId != userId) return@transactionWithResult false
                    for (change in page.changes) {
                        if (change.entityType != SyncEntityType.ACTIVITY) continue
                        when (change.op) {
                            SyncOp.UPSERT -> change.activity?.let { store(userId, it) }
                            SyncOp.DELETE -> forget(userId, change.id)
                        }
                    }
                    db.syncCursorQueries.upsertSince(userId, page.nextSince)
                    true
                }
            }
            if (!stillSignedIn) return@withLock Outcome.Failure(AppError.SessionExpired)
            applied += page.changes.size
            since = page.nextSince
            if (!page.hasMore) break
        }
        Outcome.Success(applied)
    }

    override suspend fun fetchFromGarmin(): Boolean {
        val check = apiCall { api.syncGarmin() }
        if (check !is Outcome.Success || !check.value.checked) return false
        // Even when this check brought nothing: the server's own one may have, since the last sync.
        val synced = sync()
        return synced is Outcome.Success && synced.value > 0
    }

    override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> {
        val result = apiCall { api.importActivities(fileName, bytes) }
        if (result is Outcome.Success && result.value.imported > 0) {
            sync() // offline right after a successful upload is unlikely; the next sync catches up if so
        }
        return result.map { it.toDomain() }
    }

    override suspend fun cachedSummary(id: String): ActivitySummary? {
        val userId = session.currentUserId ?: return null
        return withContext(io) { db.cachedActivityQueries.selectById(id, userId).executeAsOneOrNull() }
            ?.let { decode(it).toDomain() }
    }

    override suspend fun cachedDetail(id: String): ActivityDetailBundle? {
        val userId = session.currentUserId ?: return null
        val (row, listEntry) = withContext(io) {
            db.cachedActivityDetailQueries.selectById(id, userId).executeAsOneOrNull() to
                db.cachedActivityQueries.selectById(id, userId).executeAsOneOrNull()
        }
        if (row == null) return null
        return try {
            val detail = ContractsJson.decodeFromString(ActivityDetailDto.serializer(), row.detail_json).toDomain()
            val streams = row.streams_json?.let { ContractsJson.decodeFromString(ActivityStreamsDto.serializer(), it).toDomain() }
            // The list entry is kept current by sync (a rename, say); the saved detail may be older.
            val summary = listEntry?.let { decode(it).toDomain() } ?: detail.summary
            ActivityDetailBundle(detail.copy(summary = summary), streams)
        } catch (_: SerializationException) {
            null // saved by an older app version in a shape this one can't read: fetch it again
        }
    }

    override suspend fun refreshDetail(id: String): Outcome<ActivityDetailBundle> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val (detail, streams) = coroutineScope {
            val d = async { apiCall { api.activityDetail(id) } }
            val s = async { apiCall { api.activityStreams(id, STREAM_POINTS) } }
            d.await() to s.await()
        }
        val failure = (detail as? Outcome.Failure) ?: (streams as? Outcome.Failure)
        if (failure != null || detail !is Outcome.Success || streams !is Outcome.Success) {
            if (failure?.error == AppError.NotFound) {
                // Deleted elsewhere: drop it here now instead of waiting for the next sync.
                withContext(io) { db.transaction { if (session.currentUserId == userId) forget(userId, id) } }
            }
            return failure ?: Outcome.Failure(AppError.Unexpected(null))
        }
        val samples = streams.value.takeIf { it.streams.isNotEmpty() }
        val stored = withContext(io) {
            db.transactionWithResult {
                if (session.currentUserId != userId) return@transactionWithResult false
                db.cachedActivityDetailQueries.upsert(
                    id = id,
                    user_id = userId,
                    detail_json = ContractsJson.encodeToString(ActivityDetailDto.serializer(), detail.value),
                    streams_json = samples?.let { ContractsJson.encodeToString(ActivityStreamsDto.serializer(), it) },
                    fetched_at_epoch_ms = ServerClock.now().toEpochMilliseconds(),
                )
                true
            }
        }
        if (!stored) return Outcome.Failure(AppError.SessionExpired)
        return Outcome.Success(ActivityDetailBundle(detail.value.toDomain(), samples?.toDomain()))
    }

    override suspend fun add(activity: NewActivityRequest) = changed { api.addActivity(activity) }

    override suspend fun change(id: String, name: String, note: String?, hidden: Boolean?) = changed { api.changeActivity(id, ActivityChangeRequest(name, note, hidden)) }

    override suspend fun addPhoto(id: String, jpeg: ByteArray) = changed { api.addActivityPhoto(id, jpeg) }

    override suspend fun delete(id: String): Outcome<Unit> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val result = apiCall { api.deleteActivity(id) }
        // Deleted elsewhere already: gone here too.
        val gone = result is Outcome.Success || (result as? Outcome.Failure)?.error == AppError.NotFound
        if (!gone) return result
        withContext(io) { db.transaction { if (session.currentUserId == userId) forget(userId, id) } }
        return Outcome.Success(Unit)
    }

    override suspend fun removePhoto(id: String, photo: String): Outcome<ActivitySummary> {
        val userId = session.currentUserId
        val result = changed { api.removeActivityPhoto(id, photo) }
        if (result is Outcome.Success && userId != null) withContext(io) { db.cachedActivityPhotoQueries.deleteById(photo, userId) }
        return result
    }

    override suspend fun photo(id: String, photo: String): ByteArray? {
        val userId = session.currentUserId ?: return null
        withContext(io) { db.cachedActivityPhotoQueries.selectById(photo, userId).executeAsOneOrNull() }?.let { return it }
        val jpeg = (apiCall { api.activityPhoto(id, photo) } as? Outcome.Success)?.value ?: return null
        withContext(io) { db.transaction { if (session.currentUserId == userId) db.cachedActivityPhotoQueries.upsert(photo, id, userId, jpeg) } }
        return jpeg
    }

    /** The server's answer goes into the list at once, without waiting for the next sync. */
    private suspend fun changed(call: suspend () -> ActivitySummaryDto): Outcome<ActivitySummary> {
        val userId = session.currentUserId ?: return Outcome.Failure(AppError.SessionExpired)
        val result = apiCall { call() }
        if (result is Outcome.Success) withContext(io) { db.transaction { if (session.currentUserId == userId) store(userId, result.value) } }
        return result.map { it.toDomain() }
    }

    /** Removes an activity and its saved detail. Call inside a transaction. */
    private fun forget(userId: String, id: String) {
        db.cachedActivityQueries.deleteById(id, userId)
        db.cachedActivityDetailQueries.deleteById(id, userId)
        db.cachedActivityPhotoQueries.deleteByActivity(id, userId)
    }

    /** Follows the session: [block] for the signed-in user, [signedOut] otherwise. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> signedInUser(signedOut: T, block: (String) -> Flow<T>): Flow<T> =
        session.state.flatMapLatest { state ->
            if (state is SessionState.SignedIn) block(state.userId) else flowOf(signedOut)
        }

    private fun store(userId: String, dto: ActivitySummaryDto) {
        db.cachedActivityQueries.upsert(
            id = dto.id,
            user_id = userId,
            start_at_epoch_ms = dto.startAt.toEpochMilliseconds(),
            sport = dto.sport.name,
            json = ContractsJson.encodeToString(ActivitySummaryDto.serializer(), dto),
        )
    }

    private fun decode(json: String) = ContractsJson.decodeFromString(ActivitySummaryDto.serializer(), json)

    private companion object {
        const val PAGE_SIZE = 500

        /** About one sample per pixel across a phone chart; the server's default. */
        const val STREAM_POINTS = 1000
    }
}

internal fun ActivityDetailDto.toDomain() = ActivityDetail(
    summary = summary.toDomain(),
    timerS = timerS,
    maxSpeedMps = maxSpeedMps,
    maxHr = maxHr,
    avgCadence = avgCadence,
    maxCadence = maxCadence,
    cadenceUnit = cadenceUnit,
    avgPower = avgPower,
    maxPower = maxPower,
    totalDescentM = totalDescentM,
    calories = calories,
    deviceTrainingLoad = deviceTrainingLoad,
    device = device,
    laps = laps,
    splitsKm = splitsKm,
    splitsMile = splitsMile,
    bestEfforts = bestEfforts,
    shoe = shoe,
    trainingEffect = trainingEffect,
)

internal fun ActivityStreamsDto.toDomain() = ActivityStreams(originalSampleCount, cadenceUnit, streams)

internal fun ActivitySummaryDto.toDomain() = ActivitySummary(
    id = id,
    sport = sport,
    subSport = subSport,
    name = name,
    startAt = startAt,
    utcOffsetS = utcOffsetS,
    elapsedS = elapsedS,
    movingS = movingS,
    distanceM = distanceM,
    avgSpeedMps = avgSpeedMps,
    avgHr = avgHr,
    totalAscentM = totalAscentM,
    trainingLoad = trainingLoad,
    polyline = polyline,
    source = source,
    device = device,
    note = note,
    photos = photos,
    hidden = hidden,
)

internal fun ImportResultDto.toDomain() = ImportSummary(
    imported = imported,
    duplicates = duplicates,
    failed = failed,
    skipped = skipped,
    problems = items.filter { it.status == ImportStatus.FAILED }
        .map { ImportProblem(it.fileName, it.message ?: "The file could not be imported.") },
    ids = items.mapNotNull { it.activityId },
)
