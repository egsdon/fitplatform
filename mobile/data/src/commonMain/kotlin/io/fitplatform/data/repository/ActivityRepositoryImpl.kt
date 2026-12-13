package io.fitplatform.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.sync.SyncEntityType
import io.fitplatform.contracts.api.sync.SyncOp
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.AppError
import io.fitplatform.domain.ImportProblem
import io.fitplatform.domain.ImportSummary
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.map
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ActivityRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : ActivityRepository {

    private val syncMutex = Mutex()

    init {
        // Personal data must not outlive the session on a shared device.
        session.onSignOut {
            db.transaction {
                db.cachedActivityQueries.deleteAll()
                db.syncCursorQueries.deleteAll()
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(sport: Sport?): Flow<List<ActivitySummary>> = signedInUser(emptyList()) { userId ->
        val query = if (sport == null) {
            db.cachedActivityQueries.selectByUser(userId)
        } else {
            db.cachedActivityQueries.selectByUserAndSport(userId, sport.name)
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
                            SyncOp.DELETE -> db.cachedActivityQueries.deleteById(change.id, userId)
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

    override suspend fun import(fileName: String, bytes: ByteArray): Outcome<ImportSummary> {
        val result = apiCall { api.importActivities(fileName, bytes) }
        if (result is Outcome.Success && result.value.imported > 0) {
            sync() // offline right after a successful upload is unlikely; the next sync catches up if so
        }
        return result.map { it.toDomain() }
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
    }
}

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
)

internal fun ImportResultDto.toDomain() = ImportSummary(
    imported = imported,
    duplicates = duplicates,
    failed = failed,
    skipped = skipped,
    problems = items.filter { it.status == ImportStatus.FAILED }
        .map { ImportProblem(it.fileName, it.message ?: "The file could not be imported.") },
)
