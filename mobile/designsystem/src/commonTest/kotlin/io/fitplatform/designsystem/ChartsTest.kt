package io.fitplatform.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals

class ChartsTest {
    @Test
    fun ticksAreRoundStepsFromZeroCoveringTheMax() {
        assertEquals(listOf(0.0, 2.0, 4.0, 6.0), niceTicks(0.0, 5.2))
        assertEquals(listOf(0.0, 20.0, 40.0, 60.0), niceTicks(0.0, 41.0))
        assertEquals(listOf(0.0, 0.5, 1.0, 1.5), niceTicks(0.0, 1.5))
        assertEquals(listOf(0.0, 0.5), niceTicks(0.0, 0.0), "nothing to show still gives an axis")
    }

    @Test
    fun ticksNeedNotStartAtZero() {
        assertEquals(listOf(40.0, 42.0, 44.0, 46.0), niceTicks(40.3, 45.1))
        assertEquals(listOf(-20.0, 0.0, 20.0, 40.0), niceTicks(-12.0, 38.0))
        assertEquals(listOf(38.0, 39.0), niceTicks(38.9, 38.9), "a flat series isn't lost at the top of a wide axis")
    }
}
