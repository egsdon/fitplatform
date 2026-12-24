package io.fitplatform.backend.identity

import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.instantOrNull
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.uuid
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.util.UUID
import kotlin.time.Instant

data class UserRow(val id: UUID, val email: String, val passwordHash: String, val status: String)

@Repository
class UserRepository(private val jdbc: JdbcClient) {
    fun insert(id: UUID, email: String, passwordHash: String, now: Instant) {
        jdbc.sql(
            """
            insert into user_account (id, email, password_hash, status, created_at, updated_at)
            values (:id, :email, :hash, 'ACTIVE', :now, :now)
            """,
        ).param("id", id).param("email", email).param("hash", passwordHash)
            .param("now", now.toOffsetDateTime()).update()
    }

    fun findByEmail(email: String): UserRow? =
        jdbc.sql("select id, email, password_hash, status from user_account where email = :email")
            .param("email", email)
            .query { rs, _ -> UserRow(rs.uuid("id"), rs.getString("email"), rs.getString("password_hash"), rs.getString("status")) }
            .optional().orElse(null)

    fun findById(id: UUID): UserRow? =
        jdbc.sql("select id, email, password_hash, status from user_account where id = :id")
            .param("id", id)
            .query { rs, _ -> UserRow(rs.uuid("id"), rs.getString("email"), rs.getString("password_hash"), rs.getString("status")) }
            .optional().orElse(null)

    fun savePassword(id: UUID, passwordHash: String, now: Instant) {
        jdbc.sql("update user_account set password_hash = :hash, updated_at = :now where id = :id")
            .param("hash", passwordHash).param("now", now.toOffsetDateTime()).param("id", id).update()
    }

    fun existsByEmail(email: String): Boolean =
        jdbc.sql("select exists(select 1 from user_account where email = :email)")
            .param("email", email).query(Boolean::class.java).single()
}

data class RefreshTokenRow(
    val id: UUID,
    val userId: UUID,
    val familyId: UUID,
    val expiresAt: Instant,
    val revokedAt: Instant?,
)

@Repository
class RefreshTokenRepository(private val jdbc: JdbcClient) {
    fun insert(id: UUID, userId: UUID, familyId: UUID, tokenHash: ByteArray, expiresAt: Instant, now: Instant) {
        jdbc.sql(
            """
            insert into refresh_token (id, user_id, family_id, token_hash, expires_at, created_at)
            values (:id, :userId, :familyId, :hash, :expiresAt, :now)
            """,
        ).param("id", id).param("userId", userId).param("familyId", familyId).param("hash", tokenHash)
            .param("expiresAt", expiresAt.toOffsetDateTime()).param("now", now.toOffsetDateTime()).update()
    }

    fun findByHash(tokenHash: ByteArray): RefreshTokenRow? =
        jdbc.sql("select id, user_id, family_id, expires_at, revoked_at from refresh_token where token_hash = :hash")
            .param("hash", tokenHash)
            .query { rs, _ ->
                RefreshTokenRow(
                    rs.uuid("id"),
                    rs.uuid("user_id"),
                    rs.uuid("family_id"),
                    rs.instant("expires_at"),
                    rs.instantOrNull("revoked_at"),
                )
            }
            .optional().orElse(null)

    /** Revokes one token. Returns false if it was already revoked (a concurrent or replayed use). */
    fun revoke(id: UUID, now: Instant): Boolean =
        jdbc.sql("update refresh_token set revoked_at = :now where id = :id and revoked_at is null")
            .param("id", id).param("now", now.toOffsetDateTime()).update() == 1

    /** Revokes every token of [userId] but those of [keepFamily]; all of them when that is null. Answers with the families that ended. */
    fun revokeOthers(userId: UUID, keepFamily: UUID?, now: Instant): List<UUID> =
        jdbc.sql("update refresh_token set revoked_at = :now where user_id = :u and revoked_at is null and family_id is distinct from cast(:keep as uuid) returning family_id")
            .param("u", userId).param("keep", keepFamily?.toString()).param("now", now.toOffsetDateTime()).query { rs, _ -> rs.uuid("family_id") }.list().distinct()

    /** Families that ended since [since]: something was revoked, and nothing in them goes on. */
    fun endedSince(since: Instant): List<UUID> =
        jdbc.sql("select family_id from refresh_token group by family_id having max(revoked_at) >= :since and count(*) = count(revoked_at)")
            .param("since", since.toOffsetDateTime()).query { rs, _ -> rs.uuid("family_id") }.list()

    fun revokeFamily(familyId: UUID, now: Instant): Int =
        jdbc.sql("update refresh_token set revoked_at = :now where family_id = :family and revoked_at is null")
            .param("family", familyId).param("now", now.toOffsetDateTime()).update()
}
