package io.streethold.data.repository

import com.russhwolf.settings.Settings
import io.streethold.contracts.api.health.HealthRequest
import io.streethold.data.api.FitApi
import io.streethold.domain.HealthRepository
import io.streethold.domain.HealthSettings
import io.streethold.domain.Outcome
import kotlin.time.Instant

class HealthRepositoryImpl(private val api: FitApi) : HealthRepository {
    override suspend fun send(health: HealthRequest): Outcome<Int> = apiCall { api.sendHealth(health).added }

    override suspend fun forget(): Outcome<Unit> = apiCall { api.forgetHealth() }
}

class HealthSettingsImpl(private val settings: Settings) : HealthSettings {
    override var since: Instant? by Moment("health_since")
    override var lastRead: Instant? by Moment("health_read")
    override var saved: Set<String>
        get() = settings.getString(SAVED, "").split(',').filter { it.isNotEmpty() }.toSet()
        set(value) = if (value.isEmpty()) settings.remove(SAVED) else settings.putString(SAVED, value.joinToString(","))

    private inner class Moment(private val key: String) {
        operator fun getValue(owner: Any?, property: Any?): Instant? = settings.getLongOrNull(key)?.let(Instant::fromEpochMilliseconds)

        operator fun setValue(owner: Any?, property: Any?, value: Instant?) = if (value == null) settings.remove(key) else settings.putLong(key, value.toEpochMilliseconds())
    }

    private companion object {
        const val SAVED = "health_saved"
    }
}
