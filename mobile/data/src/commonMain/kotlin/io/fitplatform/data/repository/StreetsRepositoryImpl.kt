package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

class StreetsRepositoryImpl(
    private val api: FitApi,
    private val settings: Settings,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
    private val clock: Clock = ServerClock,
) : StreetsRepository {
    private val changes = MutableStateFlow(0)

    override fun observe(): Flow<TownStreetsDto?> = changes.map { cached() }.flowOn(io)

    override suspend fun savedAt(): Instant? = session.currentUserId?.let { withContext(io) { settings.getLongOrNull(savedKey(it)) } }?.let { Instant.fromEpochSeconds(it) }

    override suspend fun refresh(left: Boolean) = keep {
        val fresh = api.streets(left)
        if (left) fresh else withContext(io) { cached() }.let { old -> fresh.copy(left = old?.left.orEmpty().takeIf { old?.town == fresh.town }.orEmpty()) }
    }
    override suspend fun share(on: Boolean) = keep { api.shareStreets(on) }

    private suspend fun keep(ask: suspend () -> TownStreetsDto): Outcome<TownStreetsDto> {
        val user = session.currentUserId
        val result = apiCall { ask() }
        if (result is Outcome.Success && user != null) {
            withContext(io) {
                settings.putString(key(user), ContractsJson.encodeToString(TownStreetsDto.serializer(), result.value))
                settings.putLong(savedKey(user), clock.now().epochSeconds)
            }
            changes.update { it + 1 }
        }
        return result
    }

    override suspend fun routeTo(area: String): Outcome<StreetRoutesDto> = apiCall { api.routeToArea(area) }

    override suspend fun routes(meters: Int, loose: Boolean): Outcome<StreetRoutesDto> = apiCall { api.streetRoutes(meters, loose) }

    override suspend fun street(name: String): Outcome<StreetDto> = apiCall { api.street(name) }

    override suspend fun ofRun(id: String): Outcome<RunStreetsDto> = apiCall { api.runStreets(id) }

    private fun cached(): TownStreetsDto? {
        val json = settings.getStringOrNull(key(session.currentUserId ?: return null)) ?: return null
        return try {
            ContractsJson.decodeFromString(TownStreetsDto.serializer(), json)
        } catch (_: SerializationException) {
            null
        }
    }

    private fun key(user: String) = "streets_$user"
    private fun savedKey(user: String) = "streets_saved_$user"
}
