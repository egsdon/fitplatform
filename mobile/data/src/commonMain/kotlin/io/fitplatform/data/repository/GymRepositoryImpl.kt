package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSessionDto
import io.fitplatform.contracts.api.gym.WatchSetDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.domain.GymRepository
import io.fitplatform.domain.Outcome
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer

class GymRepositoryImpl(
    private val api: FitApi,
    private val settings: Settings,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : GymRepository {
    private val list = ListSerializer(GymSessionDto.serializer())
    private val changes = MutableStateFlow(0)

    override fun observe(): Flow<List<GymSessionDto>?> = changes.map { cached() }.flowOn(io)

    override suspend fun refresh(): Outcome<Unit> {
        val user = session.currentUserId
        return kept(user, apiCall { api.gym().sessions })
    }

    override suspend fun save(activityId: String, exercises: List<GymExerciseDto>): Outcome<Unit> {
        val user = session.currentUserId
        return kept(user, apiCall { api.saveGym(activityId, exercises).sessions })
    }

    override suspend fun watchSets(activityId: String): Outcome<List<WatchSetDto>> = apiCall { api.watchSets(activityId).sets }

    private fun cached(): List<GymSessionDto>? {
        val json = settings.getStringOrNull(key(session.currentUserId ?: return null)) ?: return null
        return try {
            ContractsJson.decodeFromString(list, json)
        } catch (_: SerializationException) {
            null
        }
    }

    private suspend fun kept(user: String?, result: Outcome<List<GymSessionDto>>): Outcome<Unit> = when (result) {
        is Outcome.Failure -> result
        is Outcome.Success -> {
            if (user != null) withContext(io) { settings.putString(key(user), ContractsJson.encodeToString(list, result.value)) }
            changes.update { it + 1 }
            Outcome.Success(Unit)
        }
    }

    /** One per account, so signing in as someone else never shows the last one's. */
    private fun key(user: String) = "gym_$user"
}
