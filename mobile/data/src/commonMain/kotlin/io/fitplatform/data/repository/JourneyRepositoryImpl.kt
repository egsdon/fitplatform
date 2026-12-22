package io.fitplatform.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.journey.CityDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.JourneysDto
import io.fitplatform.contracts.api.journey.LetterDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.JourneyRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SessionState
import io.fitplatform.domain.map
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

class JourneyRepositoryImpl(
    private val api: FitApi,
    private val db: FitDatabase,
    private val session: SessionManager,
    private val io: CoroutineDispatcher,
) : JourneyRepository {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<List<JourneyDto>?> = session.state.flatMapLatest { state ->
        if (state is SessionState.SignedIn) db.cachedJourneysQueries.selectByUser(state.userId).asFlow().mapToOneOrNull(io).map { it?.let(::read) } else flowOf(null)
    }

    override suspend fun refresh(): Outcome<Unit> {
        val user = session.currentUserId ?: return Outcome.Success(Unit)
        val answer = apiCall { api.journeys() }
        if (answer is Outcome.Success) withContext(io) {
            // Signed out meanwhile: write nothing.
            if (session.currentUserId == user) db.cachedJourneysQueries.upsert(user, ContractsJson.encodeToString(JourneysDto.serializer(), answer.value))
        }
        return answer.map { }
    }

    override suspend fun cities(query: String): Outcome<List<CityDto>> = apiCall { api.cities(query) }.map { it.cities }

    override suspend fun start(cityId: String): Outcome<Unit> = change { api.startJourney(cityId) }

    override suspend fun giveUp(id: String): Outcome<Unit> = change { api.deleteJourney(id) }

    override suspend fun letter(planId: String): Outcome<LetterDto?> = apiCall { api.planLetter(planId) }.map { it.letter }

    override suspend fun writeLetter(planId: String, text: String): Outcome<LetterDto?> = apiCall { api.writePlanLetter(planId, text) }.map { it.letter }

    private suspend fun change(call: suspend () -> Unit): Outcome<Unit> = when (val done = apiCall { call() }) {
        is Outcome.Success -> refresh()
        is Outcome.Failure -> done
    }

    private fun read(json: String): List<JourneyDto>? = try {
        ContractsJson.decodeFromString(JourneysDto.serializer(), json).journeys
    } catch (_: SerializationException) {
        null // saved by another app version in a shape this one can't read: fetch it again
    }
}
