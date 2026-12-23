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
    fun speedReadsAsAPace() {
        val mps = 1000 / 300.0
        assertClose(300.0, Units.mpsToSecondsPerKm(mps))
        assertClose(482.8032, Units.mpsToSecondsPerMile(mps))
        assertClose(482.8032, Units.pace(mps, UnitSystem.IMPERIAL))
    }

    @Test
    fun rejectsNonPositiveInputs() {
        assertFailsWith<IllegalArgumentException> { Units.mpsToSecondsPerKm(-1.0) }
    }

    @Test
    fun formatsDurations() {
        assertEquals("4:20", Units.formatDuration(260.4))
        assertEquals("0:59", Units.formatDuration(59.4))
        assertEquals("1:00", Units.formatDuration(59.6))
        assertEquals("1:02:05", Units.formatDuration(3725.0))
    }
}
