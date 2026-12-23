package io.fitplatform.domain

import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import kotlinx.coroutines.flow.Flow

/** The streets of the town where the user runs, and which of them they ran. */
interface StreetsRepository {
    /** As last saved on this phone; null when never fetched. */
    fun observe(): Flow<TownStreetsDto?>

    suspend fun refresh(): Outcome<TownStreetsDto>

    /** Play for the streets against the others in town, or stop. */
    suspend fun share(on: Boolean): Outcome<TownStreetsDto>

    /** Loops of about [meters] through streets not run yet, best first. */
    suspend fun routes(meters: Int): Outcome<StreetRoutesDto>
}
