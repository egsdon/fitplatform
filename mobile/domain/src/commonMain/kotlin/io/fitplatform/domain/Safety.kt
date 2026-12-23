package io.fitplatform.domain

import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportReason

/** Reporting and blocking people. */
interface SafetyRepository {
    suspend fun blocked(): Outcome<List<BlockedDto>>

    suspend fun block(person: String): Outcome<List<BlockedDto>>

    suspend fun unblock(person: String): Outcome<List<BlockedDto>>

    /** [comment]: the one it is about; null for the person. */
    suspend fun report(person: String, comment: String?, reason: ReportReason): Outcome<Unit>
}
