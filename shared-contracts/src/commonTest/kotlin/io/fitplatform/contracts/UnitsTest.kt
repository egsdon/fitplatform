package io.fitplatform.contracts

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UnitsTest {
    private fun assertClose(expected: Double, actual: Double, eps: Double = 1e-3) =
        assertTrue(abs(expected - actual) < eps, "expected $expected but was $actual")

    @Test
    fun paceToSpeedMatchesTheBriefExample() {
        // 1 km at 4:20/km
        assertClose(3.846, Units.secondsPerKmToMps(260.0))
        // ±5 s tolerance band → 4:25 .. 4:15
        assertClose(3.774, Units.secondsPerKmToMps(265.0))
        assertClose(3.922, Units.secondsPerKmToMps(255.0))
    }

    @Test
    fun speedToPaceRoundTrips() {
        val mps = Units.secondsPerKmToMps(300.0)
        assertClose(300.0, Units.mpsToSecondsPerKm(mps))
        assertClose(482.8032, Units.mpsToSecondsPerMile(mps))
        assertClose(482.8032, Units.pace(mps, UnitSystem.IMPERIAL))
    }

    @Test
    fun rejectsNonPositiveInputs() {
        assertFailsWith<IllegalArgumentException> { Units.secondsPerKmToMps(0.0) }
        assertFailsWith<IllegalArgumentException> { Units.mpsToSecondsPerKm(-1.0) }
    }

    @Test
    fun formatsDurations() {
        assertEquals("4:20", Units.formatDuration(260.4))
        assertEquals("0:59", Units.formatDuration(59.4))
        assertEquals("1:00", Units.formatDuration(59.6))
        assertEquals("1:02:05", Units.formatDuration(3725.0))
    }

    @Test
    fun formatsDistances() {
        assertEquals("10.01 km", Units.formatDistance(10012.4, UnitSystem.METRIC))
        assertEquals("6.22 mi", Units.formatDistance(10012.4, UnitSystem.IMPERIAL))
        assertEquals("0.50 km", Units.formatDistance(500.0, UnitSystem.METRIC))
        assertEquals("21 km", Units.formatDistance(21097.5, UnitSystem.METRIC, decimals = 0))
    }
}
