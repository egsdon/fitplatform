package io.fitplatform.data.repository

import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.SetGarminPredictionRequest
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProgressRepository
import io.fitplatform.domain.map
import kotlin.time.Clock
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

    override suspend fun setGarminPrediction(distanceMeters: Double, seconds: Int?): Outcome<List<GarminPredictionDto>> {
        val userId = session.currentUserId
        val result = apiCall { api.setGarminPrediction(SetGarminPredictionRequest(distanceMeters, seconds)) }.map { it.times }
        if (result is Outcome.Success && userId != null) withContext(io) {
            // Every saved range shows them.
            save(userId, ProgressDto.RANGES.mapNotNull { w -> read(userId, w)?.let { w to it.copy(garminPredictions = result.value) } }.toMap())
        }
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
            db.cachedProgressQueries.upsert(userId, weeks.toLong(), ContractsJson.encodeToString(ProgressDto.serializer(), p), Clock.System.now().toEpochMilliseconds())
        }
    }
}
