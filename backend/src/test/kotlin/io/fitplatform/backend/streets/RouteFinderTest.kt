package io.fitplatform.backend.streets

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteFinderTest {
    private val perLng = 111_320.0 * cos(Math.toRadians(44.8))
    private fun at(x: Int, y: Int) = 44.8 + y * 100 / 111_320.0 to 20.45 + x * 100 / perLng

    /** 3 by 3 km of streets every 200 m, with a corner every 100 m, and one street that touches none of them. */
    private val streets = (0..30 step 2).flatMap { i -> listOf(Street("n$i", (0..30).map { at(i, it) }), Street("e$i", (0..30).map { at(it, i) })) } +
        Street("far", listOf(at(60, 60), at(61, 60)))

    private fun check(r: FoundRoute, meters: Double) {
        assertTrue(abs(r.meters - meters) <= meters * 0.12, "${r.meters}")
        assertEquals(r.points.first(), r.points.last(), "a loop")
        val steps = r.points.zipWithNext { a, b -> hypot((a.first - b.first) * 111_320, (a.second - b.second) * perLng) }
        assertTrue(steps.all { abs(it - 100) < 1 }, "along the streets only")
        assertTrue(r.points.windowed(3).none { it[0] == it[2] }, "no turning on the spot")
    }

    @Test
    fun `loops are as long as asked, start at home and differ from each other`() {
        val loops = RouteFinder(streets) { _, _ -> true }.loops(at(14, 14), 6_000.0)
        assertEquals(3, loops.size)
        loops.forEach { check(it, 6_000.0); assertEquals(at(14, 14), it.points.first()); assertTrue(it.newMeters > it.meters * 0.7) }
        assertTrue(loops[1].edges.count { it in loops[0].edges } < loops[1].edges.size * 0.6)
    }

    @Test
    fun `new streets are preferred`() {
        // Everything west of the start is run.
        val loops = RouteFinder(streets) { i, m -> streets[i].let { s -> s.points[(m / 100).toInt().coerceAtMost(s.points.size - 1)].second >= at(14, 0).second } }.loops(at(14, 14), 5_000.0)
        val best = loops.first()
        check(best, 5_000.0)
        assertTrue(best.newMeters > best.meters * 0.7, "${best.newMeters} of ${best.meters}")
    }

    @Test
    fun `a way through what is to win takes all of it, dead ends too`() {
        // The middle of one street, a kilometre off, and a street that only goes there.
        val town = streets + Street("dead end", listOf(at(24, 20), at(24, 21), at(25, 21)))
        val r = RouteFinder(town) { i, m -> town[i].name == "dead end" || (town[i].name == "n20" && m in 1000.0..1400.0) }.through(at(14, 14))!!
        assertEquals(600.0, r.newMeters, 1.0)
        assertEquals(at(14, 14) to at(14, 14), r.points.first() to r.points.last())
        assertTrue(r.meters < 4_500, "${r.meters}")
        // Longer between two corners than what is to win on it.
        val long = listOf(Street("a", listOf(at(0, 0), at(20, 0))), Street("b", listOf(at(20, 0), at(20, 5), at(0, 5), at(0, 0))))
        assertEquals(300.0, RouteFinder(long) { i, m -> i == 0 && m in 200.0..500.0 }.through(at(0, 5))!!.newMeters, 30.0)
        assertNull(RouteFinder(streets) { _, _ -> false }.through(at(14, 14)))
    }

    @Test
    fun `no town, or one too small, has no loop`() {
        assertTrue(RouteFinder(emptyList()) { _, _ -> true }.loops(at(0, 0), 5_000.0).isEmpty())
        assertTrue(RouteFinder(listOf(Street(null, listOf(at(0, 0), at(3, 0))))) { _, _ -> true }.loops(at(0, 0), 5_000.0).isEmpty())
    }

    @Test
    fun `a route names its streets in order, from where it comes onto each`() {
        // One block, its south side drawn as two lines of one street, and a side without a name.
        val block = listOf(
            Street("South", listOf(at(0, 0), at(2, 0))), Street("South", listOf(at(2, 0), at(4, 0))), Street("East", listOf(at(4, 0), at(4, 3))),
            Street(null, listOf(at(4, 3), at(0, 3))), Street("West", listOf(at(0, 3), at(0, 0))),
        )
        val r = RouteFinder(block) { _, _ -> true }.loops(at(0, 0), 1_400.0).single()
        val names = r.streets.map { it.name }
        assertTrue(names == listOf("South", "East", null, "West") || names == listOf("West", null, "East", "South"), "$names")
        val from = if (names.first() == "South") listOf(0, 400, 700, 1_100) else listOf(0, 300, 700, 1_000)
        assertTrue(r.streets.zip(from).all { (s, m) -> abs(s.fromM - m) <= 1 }, "${r.streets}")
    }
}
