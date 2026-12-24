package io.fitplatform.domain

import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.TownStreetsDto
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/** The streets of the town where the user runs, and which of them they ran. */
interface StreetsRepository {
    /** As last saved on this phone; null when never fetched. */
    fun observe(): Flow<TownStreetsDto?>

    /** When that was; null when not known. */
    suspend fun savedAt(): Instant? = null

    /** Without [left], the streets not run yet stay as last saved: they are half of the answer. */
    suspend fun refresh(left: Boolean = true): Outcome<TownStreetsDto>

    /** Play for the streets against the others in town, or stop. */
    suspend fun share(on: Boolean): Outcome<TownStreetsDto>

    /** From where they usually start through an area of the territory, along what isn't theirs there. */
    suspend fun routeTo(area: String): Outcome<StreetRoutesDto> = Outcome.Success(StreetRoutesDto())

    /** Loops of about [meters], best first: through streets not run yet or, for [loose], past those of yours that go soon. */
    suspend fun routes(meters: Int, loose: Boolean = false): Outcome<StreetRoutesDto>

    /** One street of the town, by its name. */
    suspend fun street(name: String): Outcome<StreetDto> = Outcome.Failure(AppError.NotFound)

    /** What one of their runs did for their streets. */
    suspend fun ofRun(id: String): Outcome<RunStreetsDto> = Outcome.Failure(AppError.NotFound)
}
