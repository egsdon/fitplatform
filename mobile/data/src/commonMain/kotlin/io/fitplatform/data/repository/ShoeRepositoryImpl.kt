package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.NewShoeRequest
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.ShoeRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer

class ShoeRepositoryImpl(
    private val api: FitApi,
    private val settings: Settings,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : ShoeRepository {
    private val list = ListSerializer(ShoeDto.serializer())

    override suspend fun cached(): List<ShoeDto>? {
        val key = key() ?: return null
        val json = settings.getStringOrNull(key) ?: return null
        return try {
            ContractsJson.decodeFromString(list, json)
        } catch (_: SerializationException) {
            null
        }
    }

    override suspend fun refresh(): Outcome<List<ShoeDto>> = saved(apiCall { api.shoes().shoes })

    override suspend fun add(name: String, startDistanceM: Double): Outcome<List<ShoeDto>> =
        then(apiCall { api.addShoe(NewShoeRequest(name, startDistanceM)) })

    override suspend fun change(id: String, change: ShoeChangeRequest): Outcome<List<ShoeDto>> = then(apiCall { api.changeShoe(id, change) })

    override suspend fun delete(id: String): Outcome<List<ShoeDto>> = then(apiCall { api.deleteShoe(id) })

    override suspend fun setOnActivity(activityId: String, shoeId: String?): Outcome<ActivityShoeDto?> {
        val userId = session.currentUserId
        val result = apiCall { api.setActivityShoe(activityId, shoeId) }
        if (result !is Outcome.Success) return result as Outcome.Failure
        val shoe = result.value.takeIf { it.shoeId != null }
        if (userId != null) withContext(io) {
            db.transaction {
                if (session.currentUserId != userId) return@transaction
                val row = db.cachedActivityDetailQueries.selectById(activityId, userId).executeAsOneOrNull() ?: return@transaction
                val detail = try {
                    ContractsJson.decodeFromString(ActivityDetailDto.serializer(), row.detail_json)
                } catch (_: SerializationException) {
                    return@transaction
                }
                db.cachedActivityDetailQueries.upsert(
                    activityId, userId, ContractsJson.encodeToString(ActivityDetailDto.serializer(), detail.copy(shoe = shoe)), row.streams_json,
                    ServerClock.now().toEpochMilliseconds(),
                )
            }
        }
        refresh() // the shoes' kilometres changed
        return Outcome.Success(shoe)
    }

    /** After a change, the list as it now is. */
    private suspend fun then(change: Outcome<*>): Outcome<List<ShoeDto>> = when (change) {
        is Outcome.Success -> refresh()
        is Outcome.Failure -> change
    }

    private fun saved(result: Outcome<List<ShoeDto>>): Outcome<List<ShoeDto>> {
        val key = key()
        if (result is Outcome.Success && key != null) settings.putString(key, ContractsJson.encodeToString(list, result.value))
        return result
    }

    /** One per account, so signing in as someone else never shows the last one's shoes. */
    private fun key(): String? = session.currentUserId?.let { "shoes_$it" }
}
