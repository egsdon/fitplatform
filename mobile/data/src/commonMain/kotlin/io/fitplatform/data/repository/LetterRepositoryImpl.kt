package io.fitplatform.data.repository

import io.fitplatform.contracts.api.journey.LetterDto
import io.fitplatform.data.api.FitApi
import io.fitplatform.domain.LetterRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.map

class LetterRepositoryImpl(private val api: FitApi) : LetterRepository {
    override suspend fun letter(planId: String): Outcome<LetterDto?> = apiCall { api.planLetter(planId) }.map { it.letter }

    override suspend fun writeLetter(planId: String, text: String): Outcome<LetterDto?> = apiCall { api.writePlanLetter(planId, text) }.map { it.letter }
}
