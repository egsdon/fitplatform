package io.fitplatform.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals

class LampsTest {
    @Test
    fun aLampForEachDayAndTheOneThatGoesNext() {
        val all = lamps(ran = setOf(0, 4, 29), next = 29)
        assertEquals((0..29).toList(), all.map { it.daysAgo })
        assertEquals(listOf(0, 4, 29), all.filter { it.lit }.map { it.daysAgo })
        assertEquals(listOf(29), all.filter { it.next }.map { it.daysAgo })
    }

    @Test
    fun daysOutsideTheStreetAreLeftOut() = assertEquals(0, lamps(ran = setOf(30, -1), next = 30).count { it.lit || it.next })

    /** A lamp that isn't lit can't go out. */
    @Test
    fun onlyALitLampGoesOut() = assertEquals(0, lamps(ran = setOf(3), next = 5).count { it.next })
}
