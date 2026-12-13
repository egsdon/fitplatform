package io.fitplatform.backend.config

import io.fitplatform.contracts.api.ContractsJson
import kotlinx.serialization.json.Json
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Makes Spring's kotlinx.serialization converter use exactly the client's JSON settings,
 * so the backend and the apps agree on the wire format.
 */
@Configuration
class JsonConfig {
    @Bean
    fun kotlinxJson(): Json = ContractsJson
}
