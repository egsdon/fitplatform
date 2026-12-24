package io.fitplatform.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals

class WindowsTest {
    private fun w(planned: Double?, ran: Double, miles: Boolean = false) = windows(planned, ran, miles).let { Triple(it.count, it.lit, it.columns) }

    @Test
    fun aWindowForEachKilometre() {
        assertEquals(Triple(8, 0, 2), w(8_000.0, 0.0))
        assertEquals(Triple(8, 5, 2), w(8_000.0, 5_400.0))
        assertEquals(Triple(42, 0, 3), w(42_195.0, 0.0))
    }

    @Test
    fun aHairShortIsDone() = assertEquals(Triple(5, 5, 2), w(5_000.0, 4_980.0))

    @Test
    fun longerThanPlannedLightsMore() = assertEquals(Triple(7, 7, 2), w(5_000.0, 7_200.0))

    @Test
    fun withoutAPlanItIsWhatWasRun() {
        assertEquals(Triple(6, 6, 2), w(null, 6_300.0))
        assertEquals(Triple(1, 1, 2), w(null, 400.0))
    }

    @Test
    fun milesHaveTheirOwnWindows() = assertEquals(Triple(26, 0, 3), w(42_195.0, 0.0, miles = true))

    @Test
    fun threeInARowOnlyOverTwenty() {
        assertEquals(2, w(20_000.0, 0.0).third)
        assertEquals(3, w(21_000.0, 0.0).third)
    }
}
