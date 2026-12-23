package io.fitplatform.backend.integration.garmin

import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.identity.UserRepository
import io.fitplatform.backend.integration.TokenCipher
import io.fitplatform.contracts.validation.Validation
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID

/**
 * Garmin Personal API keys: the one the server's owner gave in the app, kept encrypted, and the one in its settings.
 * Garmin means them for one's own use, not for an app with many people, so only the owner of a server with exactly one
 * allowed email can give one. Everything a key brings is still kept apart by person.
 */
@Component
class GarminKeys(
    private val props: GarminProperties,
    security: SecurityProperties,
    private val users: UserRepository,
    private val jdbc: JdbcClient,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val cipher = security.tokenEncryptionKey.takeIf { it.isNotBlank() }?.let { TokenCipher(Base64.getDecoder().decode(it)) }
    private val ownerEmail = security.allowedEmails.map(Validation::normalizeEmail).filter { it.isNotEmpty() }.singleOrNull()
        ?.takeIf { !props.anySet } // everyone signs in at Garmin instead

    /** Whose the server's own key is; null before that account exists. */
    private fun owner(): UUID? = ownerEmail?.let { users.findByEmail(it)?.id }

    /** Whether [userId] can give a key in the app: they are the owner, and it can be kept encrypted. */
    fun accepts(userId: UUID): Boolean = accepted && owner() == userId

    private val accepted: Boolean = cipher != null && !props.anySet

    fun any(userId: UUID): Boolean = all(userId).isNotEmpty()

    /** Everyone with a key, whether or not Garmin still takes it. */
    fun people(): List<UUID> {
        val given = if (accepted) jdbc.sql("select user_id from garmin_key order by saved_at").query { rs, _ -> rs.getObject(1, UUID::class.java) }.list() else emptyList()
        return (listOfNotNull(if (props.personal) owner() else null) + given).distinct()
    }

    /** [userId]'s, to try in this order: the app's first, as the newer one; the server's is there for when that one ends. */
    fun all(userId: UUID): List<String> =
        listOfNotNull(given(userId), props.personalApiKey.takeIf { it.isNotBlank() && owner() == userId }).distinct()

    private fun given(user: UUID): String? {
        val c = cipher?.takeIf { accepted } ?: return null
        val enc = jdbc.sql("select api_key_enc from garmin_key where user_id = :u").param("u", user)
            .query { rs, _ -> rs.getBytes(1) }.optional().orElse(null) ?: return null
        return try {
            c.decrypt(enc, purpose(user))
        } catch (e: Exception) {
            // TOKEN_ENCRYPTION_KEY was changed: as good as no key, until a new one is given.
            log.warn("The saved Garmin key can't be read any more: {}", e.javaClass.simpleName)
            null
        }
    }

    fun save(userId: UUID, key: String, now: Instant) {
        jdbc.sql(
            """
            insert into garmin_key (user_id, api_key_enc, saved_at) values (:u, :k, :now)
            on conflict (user_id) do update set api_key_enc = excluded.api_key_enc, saved_at = excluded.saved_at
            """.trimIndent(),
        ).param("u", userId).param("k", cipher!!.encrypt(key, purpose(userId))).param("now", now.atOffset(ZoneOffset.UTC)).update()
    }

    fun forget(userId: UUID) {
        jdbc.sql("delete from garmin_key where user_id = :u").param("u", userId).update()
    }

    // Bound to the account, so a key can't be moved to another person's row.
    private fun purpose(user: UUID) = "garmin/api-key/$user"
}
