package io.fitplatform.contracts.api.integration

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class IntegrationProvider { GARMIN }

@Serializable
enum class IntegrationStatus {
    /** Never connected, or disconnected. */
    NOT_CONNECTED,
    CONNECTED,

    /** The provider no longer accepts the saved sign-in: connect again. */
    NEEDS_REAUTH,

    /** You removed this app's access at the provider: connect again to restore it. */
    REVOKED_BY_USER,
}

/** Garmin's developer program tiers (docs/04-garmin-integration.md §4.1). */
@Serializable
enum class AccessTier { PERSONAL, STARTER, ENTERPRISE }

/** What works through this connection today. Each is false until it is built and checked against the provider. */
@Serializable
data class IntegrationCapabilitiesDto(
    /** New activities arrive without importing files. */
    val activityImport: Boolean,
    /** Planned workouts are sent to the provider's calendar. */
    val workoutPublish: Boolean,
)

/**
 * One provider. [configured] is whether this server has the provider's keys: until it does, connecting isn't
 * possible and the app says so. Tokens are never sent.
 */
@Serializable
data class IntegrationDto(
    val provider: IntegrationProvider,
    val configured: Boolean,
    val status: IntegrationStatus,
    val accessTier: AccessTier? = null,
    val grantedScopes: List<String> = emptyList(),
    @Serializable(with = IsoInstantSerializer::class)
    val connectedAt: Instant? = null,
    @Serializable(with = IsoInstantSerializer::class)
    val lastSuccessfulSyncAt: Instant? = null,
    val lastError: String? = null,
    val capabilities: IntegrationCapabilitiesDto,
    /** Whether you can give your own Personal API key in the app, the first one or a new one. */
    val takesKey: Boolean = false,
)

/** Where the app sends you to sign in at the provider: open it in the system browser. */
@Serializable
data class ConnectIntegrationDto(val authorizeUrl: String)

/** The Personal API key from Garmin Connect. The server keeps it encrypted and never sends it back. */
@Serializable
data class GarminKeyRequest(val apiKey: String)

/** What asking the provider for new activities came to. */
@Serializable
data class GarminSyncDto(
    /** Whether the provider was asked, now or moments ago. False when not connected, or it can't be asked right now. */
    val checked: Boolean,
    /** New activities this brought in. More can follow by themselves: a long history comes a few at a time. */
    val imported: Int,
)
