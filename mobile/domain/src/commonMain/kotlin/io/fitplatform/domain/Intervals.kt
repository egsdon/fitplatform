package io.fitplatform.domain

import io.fitplatform.contracts.api.integration.IntervalsDto
import kotlinx.coroutines.flow.StateFlow

/**
 * intervals.icu, which puts planned workouts on a Garmin watch without a cable: the server sends them there, and
 * intervals.icu sends the next 7 days on to Garmin Connect. Fetched each time; not kept offline.
 */
interface IntervalsRepository {
    /** The status as last heard, so a page needn't wait for it; null until then. */
    val known: StateFlow<IntervalsDto?>

    suspend fun status(): Outcome<IntervalsDto>

    /** Has the server ask intervals.icu now whether workouts go on to Garmin, for someone who was just there. */
    suspend fun check(): Outcome<IntervalsDto>

    /** Gives the server the personal API key from intervals.icu; it checks it. Nothing is sent yet. */
    suspend fun connect(apiKey: String): Outcome<IntervalsDto>

    /** Sends a plan to Garmin and keeps it up to date there, or takes it off. */
    suspend fun sendPlan(id: String, send: Boolean): Outcome<IntervalsDto>

    /** The same for one workout. */
    suspend fun sendWorkout(id: String, send: Boolean): Outcome<IntervalsDto>

    /** Takes the coming workouts off intervals.icu and forgets the key. */
    suspend fun disconnect(): Outcome<Unit>
}
