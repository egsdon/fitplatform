package io.fitplatform.shared

import io.fitplatform.shared.activities.RouteGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RouteGeometryTest {
    @Test
    fun gpsGapsBreakTheLineAndLoneFixesAreNotDrawnAsLines() {
        val a = 44.80 to 10.36
        val b = 44.81 to 10.37
        val lone = 44.82 to 10.35
        val c = 44.79 to 10.38
        val d = 44.78 to 10.39

        val route = RouteGeometry.of(listOf(null, a, b, null, lone, null, null, c, d, null))!!

        // Two stretches; the lone fix between gaps can't make a line, but still counts for the extent.
        assertEquals(listOf(listOf(a, b), listOf(c, d)), route.segments)
        assertEquals(a, route.start)
        assertEquals(d, route.finish)
        assertEquals(44.78, route.south)
        assertEquals(44.82, route.north)
        assertEquals(10.35, route.west)
        assertEquals(10.39, route.east)
    }

    @Test
    fun nothingToDrawWithoutTwoFixesInARow() {
        assertNull(RouteGeometry.of(emptyList()))
        assertNull(RouteGeometry.of(listOf(null, 44.8 to 10.3, null, 44.9 to 20.5)))
    }
}
