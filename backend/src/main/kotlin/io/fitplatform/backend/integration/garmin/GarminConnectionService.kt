package io.fitplatform.backend.integration.garmin

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.integration.IntegrationRepository
import io.fitplatform.backend.integration.IntegrationRow
import io.fitplatform.backend.integration.OAuthException
import io.fitplatform.backend.integration.OAuthTokenClient
import io.fitplatform.backend.integration.StoredStatus
import io.fitplatform.backend.integration.TokenCipher
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.integration.AccessTier
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationCapabilitiesDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationProvider
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.contracts.validation.Validation
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/**
 * A person's connection to Garmin, in one of two ways ([GarminProperties]).
 *
 * With a Personal API key ([GarminKeys]) there is nothing to sign in to: the owner's account is connected, and
 * [GarminSyncService] brings their activities over.
 *
 * With the Connect Developer Program's client id: OAuth 2.0 with PKCE, then the tokens, encrypted. This is the standard
 * part, which needs no knowledge of Garmin's own API. Reading activities that way, and deregistering at Garmin on
 * disconnect, are written from that program's documentation once there is access (docs/06-your-part.md, item 2);
 * until then [IntegrationCapabilitiesDto] says nothing syncs through it.
 */
@Service
class GarminConnectionService(
    private val props: GarminProperties,
    private val security: SecurityProperties,
    private val repo: IntegrationRepository,
    private val keys: GarminKeys,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val cipher: TokenCipher?
    private val tokens: OAuthTokenClient?

    init {
        check(!props.personal || !props.anySet) {
            "Garmin is set up twice. Use either GARMIN_PERSONAL_API_KEY or the other GARMIN_ settings, not both."
        }
        check(!props.personal || allowedEmails().size == 1) {
            "GARMIN_PERSONAL_API_KEY reads one person's own Garmin data, so ALLOWED_EMAILS must be exactly that person's email."
        }
        check(!props.anySet || props.oauth) {
            "Garmin is partly set up. Set all of GARMIN_CLIENT_ID, GARMIN_AUTHORIZE_URL, GARMIN_TOKEN_URL and " +
                "GARMIN_REDIRECT_URI (fitplatform.garmin.*), or none of them."
        }
        val key = security.tokenEncryptionKey
        check(!props.oauth || key.isNotBlank()) {
            "Garmin is set up but TOKEN_ENCRYPTION_KEY (fitplatform.security.token-encryption-key) isn't: tokens are " +
                "stored encrypted. Generate one with: openssl rand -base64 32"
        }
        cipher = key.takeIf { it.isNotBlank() }?.let { TokenCipher(Base64.getDecoder().decode(it)) }
        tokens = if (props.oauth) {
            val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
            val factory = JdkClientHttpRequestFactory(http).apply { setReadTimeout(Duration.ofSeconds(30)) }
            OAuthTokenClient(props.tokenUrl, props.clientId, props.clientSecret, RestClient.builder().requestFactory(factory).build())
        } else {
            null
        }
    }

    /** Whether there is a Personal API key, from the settings or from the app. */
    val personal: Boolean get() = keys.any

    val configured: Boolean get() = props.oauth || personal

    /** The account the Personal API key is for; null without a key, or before that account exists. */
    fun personalOwner(): UUID? = if (personal) keys.owner() else null

    private fun allowedEmails() = security.allowedEmails.map(Validation::normalizeEmail).filter { it.isNotEmpty() }

    fun status(userId: UUID): IntegrationDto {
        val status = toDto(repo.find(userId, PROVIDER)).copy(takesKey = keys.accepts(userId))
        // Someone else's account on the owner's server: the key isn't theirs.
        return if (personal && personalOwner() != userId) status.copy(configured = false, status = IntegrationStatus.NOT_CONNECTED) else status
    }

    fun toDto(row: IntegrationRow?) = IntegrationDto(
        provider = PROVIDER,
        configured = configured,
        status = when (row?.status) {
            // With the owner's key there is nothing to do first.
            null -> if (personal) IntegrationStatus.CONNECTED else IntegrationStatus.NOT_CONNECTED
            StoredStatus.DISCONNECTED -> IntegrationStatus.NOT_CONNECTED
            StoredStatus.CONNECTED -> IntegrationStatus.CONNECTED
            StoredStatus.NEEDS_REAUTH -> IntegrationStatus.NEEDS_REAUTH
            StoredStatus.REVOKED_BY_USER -> IntegrationStatus.REVOKED_BY_USER
        },
        accessTier = row?.accessTier ?: props.accessTier.takeIf { configured },
        grantedScopes = row?.grantedScopes.orEmpty(),
        connectedAt = row?.connectedAt?.takeIf { row.status == StoredStatus.CONNECTED },
        lastSuccessfulSyncAt = row?.lastSuccessfulSyncAt,
        lastError = row?.lastError,
        // The Personal API only reads: sending workouts takes the program for organizations.
        capabilities = IntegrationCapabilitiesDto(activityImport = personal, workoutPublish = false),
    )

    /** Starts a sign-in at Garmin: the address the app opens. Valid for [PENDING_TTL], once. */
    fun start(userId: UUID): ConnectIntegrationDto {
        if (!props.oauth) throw notConfigured()
        val now = now()
        repo.deleteExpiredPending(now)
        val verifier = Pkce.codeVerifier()
        val state = Pkce.state()
        repo.savePending(state, userId, PROVIDER, cipher!!.encrypt(verifier, VERIFIER), now + PENDING_TTL)
        val params = buildList {
            add("response_type" to "code")
            add("client_id" to props.clientId)
            add("redirect_uri" to props.redirectUri)
            add("code_challenge" to Pkce.challenge(verifier))
            add("code_challenge_method" to "S256")
            add("state" to state)
            if (props.scopes.isNotBlank()) add("scope" to props.scopes)
        }
        val query = params.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        val separator = if ('?' in props.authorizeUrl) "&" else "?"
        return ConnectIntegrationDto("${props.authorizeUrl}$separator$query")
    }

    /**
     * Garmin sent the browser back. Exchanges the code and saves the tokens, then answers where to send the browser:
     * back to the app, with `result=connected`, or `result=error` and a `reason` (`denied`, `expired`,
     * `exchange_failed`, `provider_error`, `not_configured`).
     */
    fun finish(state: String?, code: String?, error: String?): URI {
        if (!props.oauth) return appReturn("error", "not_configured")
        val now = now()
        val pending = state?.let { repo.takePending(it, PROVIDER) } ?: return appReturn("error", "expired")
        if (pending.expiresAt < now) return appReturn("error", "expired")
        if (error != null) return appReturn("error", if (error == "access_denied") "denied" else "provider_error")
        if (code.isNullOrBlank()) return appReturn("error", "provider_error")

        val c = cipher!!
        val verifier = c.decrypt(pending.codeVerifierEnc, VERIFIER)
        val set = try {
            tokens!!.exchangeCode(code, verifier, props.redirectUri)
        } catch (e: OAuthException) {
            log.warn("Garmin code exchange failed for {}: {}", pending.userId, e.error)
            return appReturn("error", "exchange_failed")
        }
        val user = pending.userId
        repo.saveConnected(
            userId = user,
            provider = PROVIDER,
            tier = props.accessTier,
            accessTokenEnc = c.encrypt(set.accessToken, access(user)),
            refreshTokenEnc = set.refreshToken?.let { c.encrypt(it, refresh(user)) },
            expiresAt = set.expiresInSeconds?.let { now + it.seconds },
            scopes = set.scopes,
            now = now,
        )
        return appReturn("connected", null)
    }

    /**
     * An access token that is good for at least a minute, refreshed first if needed; null when not connected. A
     * refused refresh means connecting again: the integration becomes NEEDS_REAUTH. For the Garmin API client, once
     * it exists. Two refreshes at once for one person aren't prevented here; the sync queue runs one job per person.
     */
    fun accessToken(userId: UUID): String? {
        val row = repo.find(userId, PROVIDER)?.takeIf { it.status == StoredStatus.CONNECTED } ?: return null
        val c = cipher ?: return null
        val accessEnc = row.accessTokenEnc ?: return null
        val now = now()
        val expires = row.tokenExpiresAt
        if (expires == null || expires > now + REFRESH_MARGIN) return c.decrypt(accessEnc, access(userId))

        val refreshToken = row.refreshTokenEnc?.let { c.decrypt(it, refresh(userId)) }
        if (refreshToken == null || tokens == null) {
            repo.markNeedsReauth(userId, PROVIDER, "The Garmin sign-in expired. Connect again.", now)
            return null
        }
        val set = try {
            tokens.refresh(refreshToken)
        } catch (e: OAuthException) {
            if (!e.invalidGrant) throw e
            repo.markNeedsReauth(userId, PROVIDER, "Garmin no longer accepts this app's sign-in. Connect again.", now)
            return null
        }
        repo.saveTokens(
            userId, PROVIDER,
            c.encrypt(set.accessToken, access(userId)),
            (set.refreshToken ?: refreshToken).let { c.encrypt(it, refresh(userId)) },
            set.expiresInSeconds?.let { now + it.seconds },
            now,
        )
        return set.accessToken
    }

    /**
     * Stops the sync and forgets the tokens, and the key given in the app, here. Activities already imported stay. Garmin isn't told: remove the app's
     * access, or the Personal API key, in Garmin Connect's settings too.
     */
    fun disconnect(userId: UUID) {
        val now = now()
        if (personalOwner() == userId) repo.connectIfNew(userId, PROVIDER, AccessTier.PERSONAL, now) // so there is a row to turn off
        repo.disconnect(userId, PROVIDER, now)
        keys.forget(userId)
    }

    /** The app's own link, with how connecting went. */
    fun appReturn(result: String, reason: String?): URI {
        val query = listOfNotNull("result=$result", reason?.let { "reason=$it" }).joinToString("&")
        val separator = if ('?' in props.appReturnUrl) "&" else "?"
        return URI.create("${props.appReturnUrl}$separator$query")
    }

    fun notConfigured() = ApiException(
        HttpStatus.SERVICE_UNAVAILABLE,
        ErrorCodes.GARMIN_NOT_CONFIGURED,
        "Garmin isn't set up on this server",
        "This server doesn't have Garmin's keys yet. Until it does, import .FIT files instead.",
    )

    private fun now(): Instant = clock.instant().toKotlinInstant()

    private fun encode(v: String) = URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")

    companion object {
        val PROVIDER = IntegrationProvider.GARMIN
        val PENDING_TTL = 10.minutes
        private val REFRESH_MARGIN = 60.seconds
        private const val VERIFIER = "garmin/pkce-verifier"

        // Bound to the account, so a token can't be moved to another person's row.
        private fun access(user: UUID) = "garmin/access/$user"
        private fun refresh(user: UUID) = "garmin/refresh/$user"
    }
}
