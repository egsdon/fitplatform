package io.fitplatform.backend.integration.garmin

import io.fitplatform.contracts.api.integration.AccessTier
import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/**
 * Garmin settings (docs/06-your-part.md, items 1 and 2): either a Personal API key, which reads its owner's data on a
 * server for one person, or the client id and URLs of the Connect Developer Program for organizations, where each
 * person signs in at Garmin (OAuth 2.0 with PKCE). All empty: connecting answers `503 GARMIN_NOT_CONFIGURED` and the
 * app says Garmin isn't set up on this server.
 */
@ConfigurationProperties("fitplatform.garmin")
data class GarminProperties(
    /** Made at connect.garmin.com → Settings → Personal API key. It expires after the time chosen there, a year at most. */
    val personalApiKey: String = "",
    val personalBaseUrl: String = "https://personal.connectapi.garmin.com",
    /** Between downloads in the scheduled sync, to be gentle: Garmin doesn't publish its limits. */
    val downloadPause: Duration = Duration.ofMillis(500),
    val clientId: String = "",
    /** Sent with the code exchange when Garmin issues one. */
    val clientSecret: String = "",
    /** Garmin's page where you sign in and allow this app. */
    val authorizeUrl: String = "",
    /** Garmin's token endpoint. */
    val tokenUrl: String = "",
    /** This server's public address of [io.fitplatform.contracts.api.ApiPaths.GARMIN_CALLBACK], as registered with Garmin. */
    val redirectUri: String = "",
    /** Space-separated scopes to ask for, if Garmin's spec wants them named; empty asks for what the key allows. */
    val scopes: String = "",
    val accessTier: AccessTier = AccessTier.PERSONAL,
    /** Where the browser goes back to the app afterwards: the apps' own link (`fitplatform://`). */
    val appReturnUrl: String = "fitplatform://integrations/garmin",
) {
    val personal: Boolean get() = personalApiKey.isNotBlank()

    /** Whether enough is set to sign in at Garmin. A partial setup fails at startup instead. */
    val oauth: Boolean
        get() = listOf(clientId, authorizeUrl, tokenUrl, redirectUri).all { it.isNotBlank() }

    val anySet: Boolean
        get() = listOf(clientId, clientSecret, authorizeUrl, tokenUrl, redirectUri).any { it.isNotBlank() }
}
