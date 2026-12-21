package io.fitplatform.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MotionTest {
    @Test
    fun partsThatComeUpTogetherComeOneAfterAnother() {
        var at = 0L
        val entrance = PageEntrance({ true }, now = { at })
        assertEquals(listOf(0, 45, 90), List(3) { entrance.nextDelay() })
        // Far down the page they wait no longer than the eighth.
        repeat(10) { entrance.nextDelay() }
        assertEquals(FitMotion.MOST_STEPS * FitMotion.STEP_MS, entrance.nextDelay())
        // What comes after a pause, such as what was loading, starts at once.
        at += 500
        assertEquals(0, entrance.nextDelay())
        assertEquals(45, entrance.nextDelay())
    }

    @Test
    fun onceThePageIsScrolledNothingMovesIn() {
        var fresh = true
        val entrance = PageEntrance({ fresh }, now = { 0L })
        assertEquals(0, entrance.nextDelay())
        fresh = false
        assertNull(entrance.nextDelay())
        assertEquals(false, entrance.moving)
    }

    @Test
    fun barsAreShareOfTheWayFromTheStubToTheTallest() {
        assertEquals(listOf(0.5f, 1f, 0f), listOf(5.0, 10.0, 0.0).shares(0.0))
        assertEquals(listOf(0f, 1f, 0.5f), listOf(2.0, 10.0, 6.0).shares(2.0))
        // All the same or nothing at all: no bar stands out.
        assertEquals(listOf(0f, 0f), listOf(0.0, 0.0).shares(0.0))
        assertEquals(emptyList(), emptyList<Double>().shares(0.0))
    }
}
