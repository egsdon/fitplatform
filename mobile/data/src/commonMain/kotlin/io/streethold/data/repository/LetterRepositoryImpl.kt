package io.streethold.data.repository

import io.streethold.contracts.api.journey.LetterDto
import io.streethold.data.api.FitApi
import io.streethold.domain.LetterRepository
import io.streethold.domain.Outcome
import io.streethold.domain.map

class LetterRepositoryImpl(private val api: FitApi) : LetterRepository {
    override suspend fun letter(planId: String): Outcome<LetterDto?> = apiCall { api.planLetter(planId) }.map { it.letter }

    override suspend fun writeLetter(planId: String, text: String): Outcome<LetterDto?> = apiCall { api.writePlanLetter(planId, text) }.map { it.letter }
}
