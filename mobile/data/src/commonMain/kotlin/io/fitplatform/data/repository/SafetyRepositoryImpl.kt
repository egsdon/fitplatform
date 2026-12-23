package io.fitplatform.data.repository

import io.fitplatform.contracts.api.safety.BlockedDto
import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.contracts.api.safety.ReportRequest
import io.fitplatform.contracts.api.safety.SafetyLinkDto
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.SafetyRepository

class SafetyRepositoryImpl(private val api: FitApi) : SafetyRepository {
    override suspend fun blocked(): Outcome<List<BlockedDto>> = apiCall { api.blocked() }

    override suspend fun block(person: String): Outcome<List<BlockedDto>> = apiCall { api.block(person) }

    override suspend fun unblock(person: String): Outcome<List<BlockedDto>> = apiCall { api.unblock(person) }

    override suspend fun report(person: String, comment: String?, reason: ReportReason): Outcome<Unit> = apiCall { api.report(ReportRequest(person, comment, reason)) }

    override suspend fun link(): Outcome<SafetyLinkDto> = apiCall { api.safetyLink() }

    override suspend fun makeLink(): Outcome<SafetyLinkDto> = apiCall { api.makeSafetyLink() }

    override suspend fun dropLink(): Outcome<SafetyLinkDto> = apiCall { api.dropSafetyLink() }

    override suspend fun tell(run: SafetyRunRequest): Outcome<Unit> = apiCall { api.safetyRun(run) }
}
