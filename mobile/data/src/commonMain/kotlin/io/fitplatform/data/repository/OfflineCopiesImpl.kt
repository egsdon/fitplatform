package io.fitplatform.data.repository

import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.OfflineCopies
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.ServerClock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** One request at a time: the server is small, and nobody waits for these. */
class OfflineCopiesImpl(
    private val activities: ActivityRepository,
    private val progress: ProgressRepository,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
    private val clock: Clock = ServerClock,
) : OfflineCopies {
    private val one = Mutex()

    override suspend fun topUp() {
        if (!one.tryLock()) return
        try {
            val userId = session.currentUserId ?: return
            val missing = withContext(io) { db.cachedActivityDetailQueries.selectMissing(userId, NEWEST).executeAsList() }
            for (id in missing) if (activities.refreshDetail(id).isOffline()) return

            val old = clock.now() - KEEP_PROGRESS_FOR
            for (weeks in ProgressDto.RANGES) {
                val savedAt = withContext(io) { db.cachedProgressQueries.selectByWeeks(userId, weeks.toLong()).executeAsOneOrNull() }?.fetched_at_epoch_ms
                // A run that just came in changes it too.
                val stale = savedAt == null || savedAt < old.toEpochMilliseconds() || missing.isNotEmpty()
                if (stale && progress.progress(weeks).isOffline()) return
            }
        } finally {
            one.unlock()
        }
    }

    private fun Outcome<*>.isOffline() = this is Outcome.Failure && (error == AppError.Network || error == AppError.SessionExpired)

    private companion object {
        /** About a month of running most days. */
        const val NEWEST = 20L
        val KEEP_PROGRESS_FOR = 12.hours
    }
}
