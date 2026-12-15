package io.fitplatform.backend.integration.garmin

import io.fitplatform.contracts.api.integration.AccessTier
import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Garmin Connect Developer Program settings (docs/06-your-part.md, items 1 and 2). All empty until you have a key:
 * then connecting answers `503 GARMIN_NOT_CONFIGURED` and the app says Garmin isn't set up on this server.
 * The URLs come from Garmin's OAuth 2.0 PKCE spec in the program's documentation.
 */
@ConfigurationProperties("fitplatform.garmin")
data class GarminProperties(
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
    /** Whether enough is set to connect. A partial setup fails at startup instead (see [GarminConfig]). */
    val configured: Boolean
        get() = listOf(clientId, authorizeUrl, tokenUrl, redirectUri).all { it.isNotBlank() }

    val anySet: Boolean
        get() = listOf(clientId, clientSecret, authorizeUrl, tokenUrl, redirectUri).any { it.isNotBlank() }
}
