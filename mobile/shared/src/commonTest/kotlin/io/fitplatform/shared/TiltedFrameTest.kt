package io.fitplatform.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.fitplatform.shared.town.TiltedFrame
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TiltedFrameTest {
    private val size = DpSize(400.dp, 300.dp)
    private val north = TiltedFrame(size, 45.0, 20.0, zoom = 15.0, bearing = 0.0)
    private fun near(a: Offset, b: Offset?, by: Float = 0.5f) = assertTrue(b != null && abs(a.x - b.x) < by && abs(a.y - b.y) < by, "$a, not $b")

    @Test
    fun its_middle_is_in_the_middle_and_what_is_farther_is_higher_and_closer_together() {
        near(Offset(200f, 150f), north.at(45.0 to 20.0))
        val a = north.at(45.001 to 20.0)!!
        val b = north.at(45.002 to 20.0)!!
        assertTrue(a.y < 150 && b.y < a.y && a.y - b.y < 150 - a.y, "$a $b")
        assertEquals(200f, a.x, 0.1f)
        val wide = { lat: Double -> north.at(lat to 20.001)!!.x - north.at(lat to 20.0)!!.x }
        assertTrue(wide(45.004) < wide(45.0) && wide(45.0) < wide(44.999))
    }

    @Test
    fun turned_to_the_east_the_east_is_up() {
        val east = north.copy(bearing = 90.0)
        assertEquals(200f, east.at(45.0 to 20.002)!!.x, 0.1f)
        assertTrue(east.at(45.0 to 20.002)!!.y < 150)
        assertTrue(east.at(45.001 to 20.0)!!.x < 200)
    }

    @Test
    fun there_and_back_is_the_same_place() {
        val f = north.copy(bearing = -20.0)
        for (p in listOf(Offset(20f, 10f), Offset(390f, 290f), Offset(200f, 150f))) near(p, f.at(f.under(p)))
    }

    @Test
    fun what_is_behind_the_camera_is_nowhere() = assertNull(north.at(44.9 to 20.0))

    private val room = TiltedFrame.Room(left = 60.dp, top = 70.dp, right = 60.dp, bottom = 40.dp)
    private fun inside(p: Offset?) = p != null && p.x in 59.5f..340.5f && p.y in 69.5f..260.5f

    @Test
    fun three_signs_close_by_are_all_in_view() {
        val signs = listOf(45.0 to 20.0, 45.004 to 20.003, 44.998 to 20.006)
        val f = TiltedFrame.over(signs, size, room)
        assertTrue(signs.all { inside(f.at(it)) }, "${signs.map(f::at)}")
        assertTrue(f.zoom <= 15.6)
    }

    @Test
    fun when_they_are_far_apart_the_first_is_in_view() {
        val f = TiltedFrame.over(listOf(45.0 to 20.0, 45.1 to 20.0), size, room)
        assertTrue(inside(f.at(45.0 to 20.0)))
        assertEquals(15.6, f.zoom, 0.001)
        assertNotNull(f.at(45.0 to 20.0))
    }

    @Test
    fun a_whole_run_is_in_view_however_long() {
        // A lap of a block, ten kilometres around town, and a marathon out of it.
        for (km in listOf(0.2, 10.0, 42.0)) {
            val side = km / 4 / 111.2
            val way = (0..40).map { i -> i / 10.0 }.map { t -> if (t < 1) 45 + side * t to 20.0 else if (t < 2) 45 + side to 20 + side * (t - 1) else if (t < 3) 45 + side * (3 - t) to 20 + side else 45.0 to 20 + side * (4 - t) }
            val f = TiltedFrame.around(way, size, room)
            assertTrue(way.all { inside(f.at(it)) }, "$km km: ${way.map(f::at)}")
        }
        assertTrue(TiltedFrame.around(listOf(45.0 to 20.0, 45.0005 to 20.0), size, room).zoom <= 16.5, "a short one isn't blown up")
    }
}
