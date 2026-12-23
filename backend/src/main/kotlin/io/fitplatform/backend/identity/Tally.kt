package io.fitplatform.backend.identity

import java.time.Clock

/** How often someone did something in the current stretch of [windowS] seconds. In memory: one server. */
class Tally(private val clock: Clock, private val windowS: Long) {
    private val counts = HashMap<String, Int>()
    private var window = 0L

    /** Until everyone starts again from zero. */
    val secondsLeft: Long get() = windowS - clock.instant().epochSecond % windowS

    @Synchronized
    fun of(who: String): Int = current()[who] ?: 0

    /** Counts one more, and says how many that makes. */
    @Synchronized
    fun add(who: String): Int = current().merge(who, 1, Int::plus)!!

    @Synchronized
    fun forget(who: String) {
        counts.remove(who)
    }

    private fun current(): HashMap<String, Int> {
        val now = clock.instant().epochSecond / windowS
        if (now != window) {
            counts.clear()
            window = now
        }
        return counts
    }
}
