package io.fitplatform.data.repository

import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationProvider
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.AppError
import io.fitplatform.domain.IntegrationRepository
import io.fitplatform.domain.Outcome

class IntegrationRepositoryImpl(private val api: FitApi) : IntegrationRepository {
    override suspend fun garmin(): Outcome<IntegrationDto> = when (val all = apiCall { api.integrations() }) {
        is Outcome.Success -> all.value.firstOrNull { it.provider == IntegrationProvider.GARMIN }
            ?.let { Outcome.Success(it) }
            ?: Outcome.Failure(AppError.Unexpected("The server listed no Garmin connection"))
        is Outcome.Failure -> all
    }

    override suspend fun startGarminConnect(): Outcome<String> = apiCall { api.connectGarmin().authorizeUrl }

    override suspend fun setGarminKey(apiKey: String): Outcome<IntegrationDto> = apiCall { api.setGarminKey(apiKey) }

    override suspend fun disconnectGarmin(): Outcome<Unit> = apiCall { api.disconnectGarmin() }
}
