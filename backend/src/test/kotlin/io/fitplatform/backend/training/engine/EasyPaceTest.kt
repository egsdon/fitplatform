package io.fitplatform.backend.training.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EasyPaceTest {
    /** Minutes at a pace and a heart rate, a sample a second. */
    private fun run(vararg parts: Triple<Int, Int, Int>): PaceSamples {
        val each = parts.flatMap { (minutes, pace, hr) -> List(minutes * 60) { 1000.0 / pace to hr.toDouble() } }
        return PaceSamples(DoubleArray(each.size) { it.toDouble() }, DoubleArray(each.size) { each[it].second }, DoubleArray(each.size) { each[it].first })
    }

    private fun easy(vararg runs: PaceSamples) = EasyPace.of(runs.toList(), 150, 166)

    @Test
    fun `the middle of the easy runs, whatever the start and the odd one were`() {
        val runs = arrayOf(
            run(Triple(5, 300, 155), Triple(30, 365, 158)),
            run(Triple(90, 350, 160)),
            run(Triple(40, 370, 152)),
        )
        assertEquals(365.0, easy(*runs)!!, 0.5)
    }

    @Test
    fun `repeats and walks say nothing about easy running`() {
        val repeats = run(*Array(8) { if (it % 2 == 0) Triple(4, 250, 188) else Triple(3, 420, 160) })
        assertNull(easy(repeats))
        assertNull(easy(run(Triple(60, 800, 155))), "walking")
        assertEquals(360.0, easy(repeats, run(Triple(40, 360, 155)))!!, 0.5)
    }

    @Test
    fun `too little of it, or no heart rate, gives none`() {
        assertNull(easy(run(Triple(20, 360, 155))), "fifteen minutes after the start")
        assertNull(easy(PaceSamples(DoubleArray(3000) { it.toDouble() }, DoubleArray(3000) { Double.NaN }, DoubleArray(3000) { 3.0 })))
        assertNull(EasyPace.of(emptyList(), 150, 166))
    }
}
