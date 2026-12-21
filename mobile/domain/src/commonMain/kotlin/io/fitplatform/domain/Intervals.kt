package io.fitplatform.domain

import io.fitplatform.contracts.api.integration.IntervalsDto

/**
 * intervals.icu, which puts planned workouts on a Garmin watch without a cable: the server sends them there, and
 * intervals.icu sends the next 7 days on to Garmin Connect. Fetched each time; not kept offline.
 */
interface IntervalsRepository {
    suspend fun status(): Outcome<IntervalsDto>

    /** Gives the server the personal API key from intervals.icu; it checks it and sends the coming workouts. */
    suspend fun connect(apiKey: String): Outcome<IntervalsDto>

    /** Takes the coming workouts off intervals.icu and forgets the key. */
    suspend fun disconnect(): Outcome<Unit>
}
