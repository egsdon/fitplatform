package io.fitplatform.backend.training.engine

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunningFitnessTest {
    /** A 20:00 5K, worked out by hand from the Daniels–Gilbert equations. */
    private val fitness = assertNotNull(RunningFitness.fromPerformance(5000.0, 20 * 60.0))

    @Test
    fun aTwentyMinute5kWorkedOutByHand() {
        // 250 m/min costs -4.60 + 0.182258 x 250 + 0.000104 x 250^2 = 47.46 ml/kg/min; 20 minutes can be held at
        // 95.30 % of VO2max, so VO2max is 49.81.
        assertEquals(49.81, fitness.vo2max, 0.01)
        // Threshold: 60 minutes at 88.80 % (44.23) is 236.1 m/min, 4:14 per km.
        assertEquals(254, fitness.thresholdSecondsPerKm)
        // Interval: 11 minutes at 100.03 % (49.82) is 260.0 m/min, 3:51 per km.
        assertEquals(231, fitness.intervalSecondsPerKm)
    }

    @Test
    fun predictionsReproduceTheResultAndMatchPublishedTables() {
        assertEquals(1200.0, fitness.predictSeconds(5000.0).toDouble(), 1.0)
        // Daniels' published tables put a 20:00 5K at about a 3:10-3:11 marathon.
        val marathon = fitness.predictSeconds(42_195.0)
        assertTrue(marathon in (3 * 3600 + 9 * 60)..(3 * 3600 + 13 * 60), "marathon prediction $marathon s")
    }

    @Test
    fun zonePacesGetFasterZoneByZone() {
        // 65 % of 49.81 is 32.38 ml/kg/min: 183.7 m/min, 5:27 per km, worked out by hand.
        assertEquals(mapOf(1 to 373, 2 to 327, 3 to 291, 4 to 254, 5 to 231), fitness.zonePaces())
    }

    @Test
    fun resultsOutsideTheEquationsRangeAreRefused() {
        assertNull(RunningFitness.fromPerformance(800.0, 150.0), "800 m is shorter than the equations cover")
        assertNull(RunningFitness.fromPerformance(42_195.0, 6 * 3600.0), "over 5 hours")
        assertNull(RunningFitness.fromPerformance(5000.0, 10 * 60.0), "a 10:00 5K implies an impossible VO2max")
    }
}
