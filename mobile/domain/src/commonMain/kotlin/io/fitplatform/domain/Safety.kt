package io.fitplatform.domain

import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.contracts.api.safety.SafetyLinkDto
import io.fitplatform.contracts.api.safety.SafetyRunRequest

/** Reporting and blocking people. */
interface SafetyRepository {
    suspend fun blocked(): Outcome<List<BlockedDto>>

    suspend fun block(person: String): Outcome<List<BlockedDto>>

    suspend fun unblock(person: String): Outcome<List<BlockedDto>>

    /** [comment]: the one it is about; null for the person. */
    suspend fun report(person: String, comment: String?, reason: ReportReason): Outcome<Unit>

    /** The page someone at home looks at; without a token there is none. */
    suspend fun link(): Outcome<SafetyLinkDto> = Outcome.Failure(AppError.NotFound)

    /** A new address, in place of the one before. */
    suspend fun makeLink(): Outcome<SafetyLinkDto> = Outcome.Failure(AppError.NotFound)
    suspend fun dropLink(): Outcome<SafetyLinkDto> = Outcome.Failure(AppError.NotFound)

    /** How the run goes, or that it is over. */
    suspend fun tell(run: SafetyRunRequest): Outcome<Unit> = Outcome.Failure(AppError.NotFound)
}
