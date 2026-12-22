package io.fitplatform.domain

import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The phone's clock put right by the server's: every answer of the server says what time it is there, and the difference
 * is added to the phone's from then on, also without a connection. The time zone stays the phone's or the profile's.
 */
open class CorrectedClock(private val phone: Clock) : Clock {
    /** How far the server's clock is ahead of the phone's; negative when the phone's is fast. */
    @Volatile
    var ahead: Duration = Duration.ZERO
        private set

    /** Told when [ahead] changes, to save it. */
    @Volatile
    var onChange: (Duration) -> Unit = {}

    override fun now(): Instant = phone.now() + ahead

    /** What the phone's own clock says at [at], for what the phone itself sets off, such as alarms. */
    fun phoneTime(at: Instant): Instant = at - ahead

    /** The server has just said it is [server] there. */
    fun heard(server: Instant) {
        val difference = server - phone.now()
        // An answer takes a moment to arrive, and no phone is right to the second: a small difference is none.
        val new = if (difference.absoluteValue < SMALL) Duration.ZERO else difference
        if ((new - ahead).absoluteValue >= SMALL || (new == Duration.ZERO && ahead != new)) set(new)
    }

    /** Back to what was saved. */
    fun restore(saved: Duration) {
        ahead = saved
    }

    /** The phone's clock was set: what was known about it no longer holds, and most likely it is right now. */
    fun forget() {
        if (ahead != Duration.ZERO) set(Duration.ZERO)
    }

    private fun set(new: Duration) {
        ahead = new
        onChange(new)
    }

    private companion object {
        val SMALL = 2.minutes
    }
}

/** The time everywhere in the app. */
object ServerClock : CorrectedClock(Clock.System)
