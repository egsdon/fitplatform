package io.fitplatform.backend.streets

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreetMapTest {
    /** Metres east and north of a corner in town. */
    private fun at(x: Double, y: Double) = 44.8 + y / 111_320.0 to 10.33 + x / (111_320.0 * cos(Math.toRadians(44.8)))
    private val east = listOf(at(0.0, 0.0), at(1000.0, 0.0))
    private val north = listOf(at(500.0, -500.0), at(500.0, 500.0))
    private val beside = listOf(at(0.0, 60.0), at(1000.0, 60.0))
    private val map = StreetMap(listOf(east, north, beside))

    private fun run(vararg points: Pair<Double, Double>) =
        points.map { (x, y) -> at(x, y) }.let { p -> map.along(p.map { it.first }.toDoubleArray(), p.map { it.second }.toDoubleArray()) }
    private fun straight(from: Double, to: Double, y: Double) = generateSequence(from) { it + 10 }.takeWhile { it <= to }.map { it to y }.toList().toTypedArray()

    @Test
    fun `a street run along counts, the ones crossed and beside it don't`() {
        val ran = run(*straight(0.0, 1000.0, 8.0))
        assertEquals(1000, map.meters { it in ran })
        assertEquals(3000, map.meters())
        val line = map.lines { it in ran }.single()
        assertEquals(east.first(), line.first())
        assertEquals(east.last(), line.last())
    }

    @Test
    fun `half a street is half, and the rest stays to run`() {
        val ran = run(*straight(0.0, 500.0, -6.0))
        assertTrue(map.meters { it in ran } in 475..525)
        assertEquals(3000, map.meters { it in ran } + map.meters { it !in ran })
    }

    @Test
    fun `lost signal, standing still and a field are no street`() {
        assertTrue(run(0.0 to 0.0, 900.0 to 0.0).isEmpty(), "a jump")
        assertTrue(run(*Array(50) { 100.0 to it % 3.0 }).isEmpty(), "standing")
        assertTrue(run(*straight(0.0, 1000.0, 30.0)).isEmpty(), "between two streets, on neither")
        val broken = doubleArrayOf(44.8, Double.NaN, 44.8)
        assertTrue(map.along(broken, doubleArrayOf(10.33, Double.NaN, 10.3305)).isEmpty())
    }

    @Test
    fun `around a place is every piece with an end that near, and no other`() {
        // Pieces of 25 m: from the crossing, each way along both streets, and the street 60 m off.
        for ((x, y) in listOf(500.0 to 0.0, 3.0 to 1.0, -90.0 to 20.0, 512.0 to 499.0, 5000.0 to 5000.0)) for (far in listOf(10.0, 101.0, 401.0)) {
            val near = listOf(east to { m: Double -> m to 0.0 }, north to { m: Double -> 500.0 to m - 500 }, beside to { m: Double -> m to 60.0 }).flatMapIndexed { street, (_, place) ->
                (0 until 40).filter { k -> listOf(k * 25.0, k * 25.0 + 25).any { m -> place(m).let { (px, py) -> hypot(px - x, py - y) <= far } } }.map { street * 40 + it }
            }
            assertEquals(near.toSet(), at(x, y).let { (lat, lng) -> map.around(lat, lng, far) }, "$x $y $far")
        }
    }
}
