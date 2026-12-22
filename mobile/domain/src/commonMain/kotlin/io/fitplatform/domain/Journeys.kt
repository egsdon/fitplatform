package io.fitplatform.domain

import io.fitplatform.contracts.api.journey.CityDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.LetterDto
import kotlinx.coroutines.flow.Flow

/** Running to a real city, and the letter to race day. */
interface JourneyRepository {
    /** Newest first, as last saved on this device; null when never fetched. */
    fun observe(): Flow<List<JourneyDto>?>

    suspend fun refresh(): Outcome<Unit>

    /** Cities whose name starts with [query]; the nearest capitals for a blank one. */
    suspend fun cities(query: String): Outcome<List<CityDto>>

    /** Sets off to [cityId], in place of a journey that hasn't arrived. */
    suspend fun start(cityId: String): Outcome<Unit>

    suspend fun giveUp(id: String): Outcome<Unit>

    /** The letter of a plan, without its words until race day; null when there is none. */
    suspend fun letter(planId: String): Outcome<LetterDto?>

    suspend fun writeLetter(planId: String, text: String): Outcome<LetterDto?>
}
