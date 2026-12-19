package io.fitplatform.backend.integration

import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import io.fitplatform.contracts.api.integration.AccessTier
import io.fitplatform.contracts.api.integration.IntegrationProvider
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.util.UUID
import kotlin.time.Instant

/** Stored statuses (V9__external_integration.sql). No row means never connected. */
enum class StoredStatus { CONNECTED, NEEDS_REAUTH, DISCONNECTED, REVOKED_BY_USER }

class IntegrationRow(
    val userId: UUID,
    val provider: IntegrationProvider,
    val status: StoredStatus,
    val accessTier: AccessTier,
    val accessTokenEnc: ByteArray?,
    val refreshTokenEnc: ByteArray?,
    val tokenExpiresAt: Instant?,
    val grantedScopes: List<String>,
    val connectedAt: Instant?,
    val lastSuccessfulSyncAt: Instant?,
    val lastError: String?,
)

class PendingAuth(val userId: UUID, val codeVerifierEnc: ByteArray, val expiresAt: Instant)

@Repository
class IntegrationRepository(private val jdbc: JdbcClient) {

    fun find(userId: UUID, provider: IntegrationProvider): IntegrationRow? =
        jdbc.sql("select * from external_integration where user_id = :u and provider = :p")
            .param("u", userId).param("p", provider.name)
            .query { rs, _ -> rs.toRow() }.optional().orElse(null)

    fun findAll(userId: UUID): List<IntegrationRow> =
        jdbc.sql("select * from external_integration where user_id = :u order by provider")
            .param("u", userId).query { rs, _ -> rs.toRow() }.list()

    fun savePending(state: String, userId: UUID, provider: IntegrationProvider, codeVerifierEnc: ByteArray, expiresAt: Instant) {
        jdbc.sql(
            "insert into oauth_pending_auth (state, user_id, provider, code_verifier_enc, expires_at) values (:s, :u, :p, :v, :e)",
        ).param("s", state).param("u", userId).param("p", provider.name).param("v", codeVerifierEnc)
            .param("e", expiresAt.toOffsetDateTime()).update()
    }

    /** Removes and returns the pending sign-in: a state works once. */
    fun takePending(state: String, provider: IntegrationProvider): PendingAuth? =
        jdbc.sql("delete from oauth_pending_auth where state = :s and provider = :p returning user_id, code_verifier_enc, expires_at")
            .param("s", state).param("p", provider.name)
            .query { rs, _ -> PendingAuth(rs.uuid("user_id"), rs.getBytes("code_verifier_enc"), rs.instantOrNull("expires_at")!!) }
            .optional().orElse(null)

    fun deleteExpiredPending(now: Instant): Int =
        jdbc.sql("delete from oauth_pending_auth where expires_at < :now").param("now", now.toOffsetDateTime()).update()

    fun saveConnected(
        userId: UUID,
        provider: IntegrationProvider,
        tier: AccessTier,
        accessTokenEnc: ByteArray,
        refreshTokenEnc: ByteArray?,
        expiresAt: Instant?,
        scopes: List<String>,
        now: Instant,
    ) {
        jdbc.sql(
            """
            insert into external_integration (id, user_id, provider, access_tier, access_token_enc, refresh_token_enc,
                token_expires_at, granted_scopes, status, connected_at, updated_at)
            values (:id, :u, :p, :tier, :access, :refresh, :exp, :scopes, 'CONNECTED', :now, :now)
            on conflict (user_id, provider) do update set
                access_tier = excluded.access_tier, access_token_enc = excluded.access_token_enc,
                refresh_token_enc = excluded.refresh_token_enc, token_expires_at = excluded.token_expires_at,
                granted_scopes = excluded.granted_scopes, status = 'CONNECTED', connected_at = excluded.connected_at,
                disconnected_at = null, last_error = null, last_error_at = null, updated_at = excluded.updated_at
            """.trimIndent(),
        ).param("id", UUID.randomUUID()).param("u", userId).param("p", provider.name).param("tier", tier.name)
            .param("access", accessTokenEnc).param("refresh", refreshTokenEnc).param("exp", expiresAt?.toOffsetDateTime())
            .param("scopes", scopes.toTypedArray()).param("now", now.toOffsetDateTime()).update()
    }

    /** The server's own key is the sign-in, so there are no tokens to keep. An existing connection stays as it is. */
    fun connectIfNew(userId: UUID, provider: IntegrationProvider, tier: AccessTier, now: Instant) {
        jdbc.sql(
            """
            insert into external_integration (id, user_id, provider, access_tier, status, connected_at, updated_at)
            values (:id, :u, :p, :tier, 'CONNECTED', :now, :now)
            on conflict (user_id, provider) do nothing
            """.trimIndent(),
        ).param("id", UUID.randomUUID()).param("u", userId).param("p", provider.name).param("tier", tier.name)
            .param("now", now.toOffsetDateTime()).update()
    }

    /** As [connectIfNew], and connects again after a disconnect or a refused key. */
    fun connectWithoutTokens(userId: UUID, provider: IntegrationProvider, tier: AccessTier, now: Instant) {
        connectIfNew(userId, provider, tier, now)
        jdbc.sql(
            """
            update external_integration set status = 'CONNECTED', access_tier = :tier, connected_at = :now,
                disconnected_at = null, last_error = null, last_error_at = null, updated_at = :now
            where user_id = :u and provider = :p and status <> 'CONNECTED'
            """.trimIndent(),
        ).param("tier", tier.name).param("now", now.toOffsetDateTime()).param("u", userId).param("p", provider.name).update()
    }

    /** The provider answered: the connection works. A disconnect made meanwhile stays. */
    fun markSynced(userId: UUID, provider: IntegrationProvider, now: Instant) {
        jdbc.sql(
            """
            update external_integration set status = 'CONNECTED', last_successful_sync_at = :now, last_error = null,
                last_error_at = null, updated_at = :now
            where user_id = :u and provider = :p and status <> 'DISCONNECTED'
            """.trimIndent(),
        ).param("now", now.toOffsetDateTime()).param("u", userId).param("p", provider.name).update()
    }

    /** The last sync failed in a way that passes by itself. */
    fun markError(userId: UUID, provider: IntegrationProvider, error: String, now: Instant) {
        jdbc.sql(
            "update external_integration set last_error = :e, last_error_at = :now, updated_at = :now where user_id = :u and provider = :p",
        ).param("e", error).param("now", now.toOffsetDateTime()).param("u", userId).param("p", provider.name).update()
    }

    fun saveTokens(userId: UUID, provider: IntegrationProvider, accessTokenEnc: ByteArray, refreshTokenEnc: ByteArray?, expiresAt: Instant?, now: Instant) {
        jdbc.sql(
            """
            update external_integration set access_token_enc = :access, refresh_token_enc = :refresh,
                token_expires_at = :exp, updated_at = :now
            where user_id = :u and provider = :p
            """.trimIndent(),
        ).param("access", accessTokenEnc).param("refresh", refreshTokenEnc).param("exp", expiresAt?.toOffsetDateTime())
            .param("now", now.toOffsetDateTime()).param("u", userId).param("p", provider.name).update()
    }

    /** The saved sign-in no longer works: the tokens go, and the app asks to connect again. */
    fun markNeedsReauth(userId: UUID, provider: IntegrationProvider, error: String, now: Instant) {
        jdbc.sql(
            """
            update external_integration set status = 'NEEDS_REAUTH', access_token_enc = null, refresh_token_enc = null,
                token_expires_at = null, last_error = :e, last_error_at = :now, updated_at = :now
            where user_id = :u and provider = :p and status <> 'DISCONNECTED'
            """.trimIndent(),
        ).param("e", error).param("now", now.toOffsetDateTime()).param("u", userId).param("p", provider.name).update()
    }

    fun disconnect(userId: UUID, provider: IntegrationProvider, now: Instant) {
        jdbc.sql(
            """
            update external_integration set status = 'DISCONNECTED', access_token_enc = null, refresh_token_enc = null,
                token_expires_at = null, granted_scopes = '{}', disconnected_at = :now, updated_at = :now
            where user_id = :u and provider = :p
            """.trimIndent(),
        ).param("now", now.toOffsetDateTime()).param("u", userId).param("p", provider.name).update()
    }

    private fun ResultSet.toRow() = IntegrationRow(
        userId = uuid("user_id"),
        provider = IntegrationProvider.valueOf(getString("provider")),
        status = StoredStatus.valueOf(getString("status")),
        accessTier = AccessTier.valueOf(getString("access_tier")),
        accessTokenEnc = getBytes("access_token_enc"),
        refreshTokenEnc = getBytes("refresh_token_enc"),
        tokenExpiresAt = instantOrNull("token_expires_at"),
        grantedScopes = (getArray("granted_scopes")?.array as? Array<*>)?.map { it.toString() }.orEmpty(),
        connectedAt = instantOrNull("connected_at"),
        lastSuccessfulSyncAt = instantOrNull("last_successful_sync_at"),
        lastError = getString("last_error"),
    )
}
