package io.fitplatform.backend.sync

import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID

/**
 * Serializes this user's writes of synced rows until the transaction ends, so `change_seq` values commit in the
 * order they were taken and a syncing client never skips one. Call it before the first write in a transaction.
 */
fun JdbcClient.lockUserChanges(userId: UUID) {
    sql("select pg_advisory_xact_lock(:key)")
        .param("key", userId.mostSignificantBits xor userId.leastSignificantBits)
        .query { _, _ -> }.list()
}
