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
 * The owner's Garmin Personal API keys: the one they gave in the app, kept encrypted, and the one in the server's
 * settings. A key reads one person's data, so there is only an owner on a server for exactly one email.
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

    /** Whose key it is, or would be; null before that account exists. */
    fun owner(): UUID? = ownerEmail?.let { users.findByEmail(it)?.id }

    /** Whether [userId] can give a key in the app: they are the owner, and it can be kept encrypted. */
    fun accepts(userId: UUID): Boolean = cipher != null && owner() == userId

    val any: Boolean get() = props.personal || all().isNotEmpty()

    /** To try in this order: the app's first, as the newer one; the server's is there for when that one ends. */
    fun all(): List<String> = listOfNotNull(given(), props.personalApiKey.takeIf { it.isNotBlank() }).distinct()

    private fun given(): String? {
        val c = cipher ?: return null
        val user = owner() ?: return null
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
