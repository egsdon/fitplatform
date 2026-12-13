package io.fitplatform.backend.idempotency

import io.fitplatform.backend.common.toOffsetDateTime
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Instant

data class IdempotencyRecord(
    val requestHash: ByteArray,
    /** Null while the first request with this key is still running. */
    val responseStatus: Int?,
    val contentType: String?,
    val body: ByteArray?,
)

/** Each statement runs in its own auto-committed transaction, independent of the request's work. */
@Repository
class IdempotencyRepository(private val jdbc: JdbcClient) {

    /** Claims the key for this request. Returns false if another request already holds it. */
    fun tryClaim(userId: UUID, key: String, requestHash: ByteArray, now: Instant, ttl: Duration): Boolean {
        jdbc.sql("delete from idempotency_record where user_id = :u and key = :k and created_at < :cutoff")
            .param("u", userId).param("k", key).param("cutoff", (now - ttl).toOffsetDateTime()).update()
        return jdbc.sql(
            """
            insert into idempotency_record (user_id, key, request_hash, created_at)
            values (:u, :k, :h, :now) on conflict do nothing
            """,
        ).param("u", userId).param("k", key).param("h", requestHash).param("now", now.toOffsetDateTime())
            .update() == 1
    }

    fun find(userId: UUID, key: String): IdempotencyRecord? =
        jdbc.sql("select request_hash, response_status, content_type, body from idempotency_record where user_id = :u and key = :k")
            .param("u", userId).param("k", key)
            .query { rs, _ ->
                IdempotencyRecord(
                    rs.getBytes("request_hash"),
                    rs.getInt("response_status").takeUnless { rs.wasNull() },
                    rs.getString("content_type"),
                    rs.getBytes("body"),
                )
            }.optional().orElse(null)

    fun complete(userId: UUID, key: String, status: Int, contentType: String?, body: ByteArray) {
        jdbc.sql(
            """
            update idempotency_record set response_status = :s, content_type = :ct, body = :b
            where user_id = :u and key = :k
            """,
        ).param("u", userId).param("k", key).param("s", status).param("ct", contentType).param("b", body).update()
    }

    /** Frees the key after a server error so the client can retry with it. */
    fun release(userId: UUID, key: String) {
        jdbc.sql("delete from idempotency_record where user_id = :u and key = :k and response_status is null")
            .param("u", userId).param("k", key).update()
    }
}
