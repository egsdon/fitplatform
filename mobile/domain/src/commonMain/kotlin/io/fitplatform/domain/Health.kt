package io.fitplatform.domain

import io.fitplatform.contracts.api.health.HealthRequest
import kotlin.time.Instant

/** What the phone's health app has of you, kept with your account. */
interface HealthRepository {
    /** How many activities were new. */
    suspend fun send(health: HealthRequest): Outcome<Int>

    /** Takes the days away again; activities stay. */
    suspend fun forget(): Outcome<Unit>
}

/** The link to the phone's health app, on this phone. */
interface HealthSettings {
    /** Since when; null while it is off. */
    var since: Instant?

    /** When it was last read. */
    var lastRead: Instant?

    /** The runs recorded here that were saved there, by id. */
    var saved: Set<String>
}
