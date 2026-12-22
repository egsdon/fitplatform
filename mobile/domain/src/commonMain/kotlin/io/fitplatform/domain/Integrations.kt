package io.fitplatform.domain

import io.fitplatform.contracts.api.integration.IntegrationDto

/** Connections to other services: Garmin. Fetched each time; not kept offline. */
interface IntegrationRepository {
    suspend fun garmin(): Outcome<IntegrationDto>

    /** The address of Garmin's sign-in page, to open in the browser. The browser comes back through an app link. */
    suspend fun startGarminConnect(): Outcome<String>

    /** Gives the server your own Personal API key; it answers once Garmin has accepted it. Not kept on the phone. */
    suspend fun setGarminKey(apiKey: String): Outcome<IntegrationDto>

    /** Forgets the connection on the server. Activities already imported stay. */
    suspend fun disconnectGarmin(): Outcome<Unit>
}
