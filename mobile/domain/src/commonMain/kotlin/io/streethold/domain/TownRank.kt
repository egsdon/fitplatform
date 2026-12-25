package io.streethold.domain

import io.streethold.contracts.api.rank.TownRankDto

/** The ranking of the runners in the user's town; from the server each time, never saved. */
interface TownRankRepository {
    suspend fun get(): Outcome<TownRankDto>

    /** Join it, or leave. */
    suspend fun join(on: Boolean): Outcome<TownRankDto>
}
