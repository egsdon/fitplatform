package io.fitplatform.backend.streets

import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreetMapTest {
    /** Metres east and north of a corner in town. */
    private fun at(x: Double, y: Double) = 44.8 + y / 111_320.0 to 20.45 + x / (111_320.0 * cos(Math.toRadians(44.8)))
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
        assertTrue(map.along(broken, doubleArrayOf(20.45, Double.NaN, 20.4505)).isEmpty())
    }
}
