package io.fitplatform.data.repository

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class IntervalsRepositoryImpl(private val api: FitApi) : IntervalsRepository {
    private val _known = MutableStateFlow<IntervalsDto?>(null)
    override val known: StateFlow<IntervalsDto?> = _known.asStateFlow()

    override suspend fun status(): Outcome<IntervalsDto> = heard { api.intervals() }

    override suspend fun check(): Outcome<IntervalsDto> = heard { api.checkIntervals() }

    override suspend fun connect(apiKey: String): Outcome<IntervalsDto> = heard { api.connectIntervals(apiKey) }

    override suspend fun sendPlan(id: String, send: Boolean): Outcome<IntervalsDto> = heard { api.chooseForIntervals(ApiPaths.intervalsPlan(id), send) }

    override suspend fun sendWorkout(id: String, send: Boolean): Outcome<IntervalsDto> = heard { api.chooseForIntervals(ApiPaths.intervalsWorkout(id), send) }

    override suspend fun disconnect(): Outcome<Unit> = apiCall { api.disconnectIntervals() }.also { if (it is Outcome.Success) _known.value = null }

    /** Signed out: the next person's is asked anew. */
    fun forget() {
        _known.value = null
    }

    private suspend fun heard(call: suspend () -> IntervalsDto): Outcome<IntervalsDto> =
        apiCall { call() }.also { if (it is Outcome.Success) _known.value = it.value }
}
