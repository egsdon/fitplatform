package io.streethold.data.repository

import io.streethold.contracts.api.ContractsJson
import io.streethold.contracts.api.progress.ProgressDto
import io.streethold.data.api.FitApi
import io.streethold.data.auth.SessionManager
import io.streethold.data.db.FitDatabase
import io.streethold.domain.Outcome
import io.streethold.domain.ProgressRepository
import io.streethold.domain.ServerClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

class ProgressRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : ProgressRepository {
    override suspend fun cached(weeks: Int): ProgressDto? {
        val userId = session.currentUserId ?: return null
        return withContext(io) { read(userId, weeks) }
    }

    override suspend fun progress(weeks: Int): Outcome<ProgressDto> {
        val userId = session.currentUserId
        val result = apiCall { api.progress(weeks) }
        if (result is Outcome.Success && userId != null) withContext(io) { save(userId, mapOf(weeks to result.value)) }
        return result
    }

    private fun read(userId: String, weeks: Int): ProgressDto? {
        val row = db.cachedProgressQueries.selectByWeeks(userId, weeks.toLong()).executeAsOneOrNull() ?: return null
        return try {
            ContractsJson.decodeFromString(ProgressDto.serializer(), row.json)
        } catch (_: SerializationException) {
            null // saved by another app version in a shape this one can't read: fetch it again
        }
    }

    private fun save(userId: String, byWeeks: Map<Int, ProgressDto>) = db.transaction {
        // A sign-out while the request was in flight already wiped the cache: write nothing.
        if (session.currentUserId != userId) return@transaction
        byWeeks.forEach { (weeks, p) ->
            db.cachedProgressQueries.upsert(userId, weeks.toLong(), ContractsJson.encodeToString(ProgressDto.serializer(), p), ServerClock.now().toEpochMilliseconds())
        }
    }
}
