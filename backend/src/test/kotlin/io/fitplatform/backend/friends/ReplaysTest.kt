package io.fitplatform.backend.friends

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplaysTest {
    /** A way through corners in metres east and north, at a steady speed. */
    private fun run(mps: Double, vararg corners: Pair<Int, Int>): Track {
        val points = mutableListOf<Pair<Double, Double>>()
        val seconds = mutableListOf<Int>()
        var gone = 0.0
        corners.toList().zipWithNext().forEach { (a, b) ->
            val length = abs(b.first - a.first) + abs(b.second - a.second)
            for (m in 0 until length step 15) {
                val part = m.toDouble() / length
                points += (a.second + (b.second - a.second) * part) / 111_195 to (a.first + (b.first - a.first) * part) / 111_195
                seconds += ((gone + m) / mps).toInt()
            }
            gone += length
        }
        return Track(points, seconds)
    }

    @Test
    fun `the stretch both ran is found, each in its own time`() {
        // Along the same 2 km north, one coming from the west, the other going on to the east.
        val mine = run(4.0, -1000 to 0, 0 to 0, 0 to 2000)
        val theirs = run(2.5, 10 to 0, 10 to 2000, 1500 to 2000)
        val (a, b) = Replays.common(mine, theirs)!!
        assertTrue(a.points.size in 98..104, "${a.points.size}")
        assertEquals(0 to 0, a.seconds.first() to b.seconds.first())
        assertTrue(a.seconds.last() in 480..520, "${a.seconds.last()}")
        assertTrue(b.seconds.last() in 780..830, "${b.seconds.last()}")
        assertEquals(a.seconds, a.seconds.sorted())
    }

    @Test
    fun `the other way round, elsewhere or only a little together is nothing`() {
        val north = run(3.0, 0 to 0, 0 to 3000)
        assertNull(Replays.common(north, run(3.0, 0 to 3000, 0 to 0)))
        assertNull(Replays.common(north, run(3.0, 200 to 0, 200 to 3000)))
        assertNull(Replays.common(north, run(3.0, -2000 to 0, 0 to 0, 0 to 800, 2000 to 800)))
    }

    @Test
    fun `a loop run twice is compared lap by lap`() {
        val lap = arrayOf(0 to 0, 0 to 600, 600 to 600, 600 to 0, 0 to 0)
        val twice = run(3.0, *lap, *lap.drop(1).toTypedArray())
        val (a, b) = Replays.common(twice, run(3.3, *lap, *lap.drop(1).toTypedArray()))!!
        assertTrue(a.points.size in 235..242 && b.points.size in 235..242, "${a.points.size} ${b.points.size}")
    }
}
