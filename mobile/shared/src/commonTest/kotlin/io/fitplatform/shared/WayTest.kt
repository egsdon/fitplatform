package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.RouteStreetDto
import io.fitplatform.shared.record.Turn
import io.fitplatform.shared.record.WayCue
import io.fitplatform.shared.record.WayFollower
import io.fitplatform.shared.record.WayWords
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WayTest {
    private val lat0 = 44.8
    private val lng0 = 20.45
    private fun at(north: Double, east: Double) = lat0 + north / 111_195.0 to lng0 + east / (111_195.0 * cos(lat0 * PI / 180))

    private fun encode(points: List<Pair<Double, Double>>): String = buildString {
        var a = 0
        var b = 0
        for ((lat, lng) in points) {
            val y = (lat * 1e5).roundToInt()
            val x = (lng * 1e5).roundToInt()
            for (d in listOf(y - a, x - b)) {
                var v = if (d < 0) (d shl 1).inv() else d shl 1
                while (v >= 0x20) { append((((v and 0x1f) or 0x20) + 63).toChar()); v = v shr 5 }
                append((v + 63).toChar())
            }
            a = y
            b = x
        }
    }

    /** North 300 m, right, east 300 m, right, south 300 m, right, back west to the start. */
    private val block = listOf(at(0.0, 0.0), at(300.0, 0.0), at(300.0, 300.0), at(0.0, 300.0), at(0.0, 0.0))

    private fun WayFollower.go(points: List<Pair<Double, Double>>, step: Double = 3.0): List<WayCue> = points.zipWithNext().flatMap { (a, b) ->
        val n = maxOf(1, (kotlin.math.hypot((b.first - a.first) * 111_195, (b.second - a.second) * 111_195 * cos(lat0 * PI / 180)) / step).toInt())
        (0 until n).flatMap { i -> move(a.first + (b.first - a.first) * i / n, a.second + (b.second - a.second) * i / n, 3.0) }
    }

    @Test
    fun around_the_block_each_turn_is_said_before_and_at_it() {
        val f = WayFollower(encode(block))
        assertEquals(listOf(Turn.RIGHT, Turn.RIGHT, Turn.RIGHT), f.turns.map { it.turn })
        val cues = f.go(block + at(0.0, 0.0))
        assertEquals(7, cues.size, "$cues")
        assertTrue(cues[0] is WayCue.Soon && cues[1] == WayCue.Now(Turn.RIGHT))
        assertEquals("In 50 metres, right.", WayWords.say(cues[0], UnitSystem.METRIC).english())
        assertEquals(WayCue.Done, cues.last())
        assertTrue(f.state.done)
    }

    @Test
    fun a_turn_has_the_name_of_the_street_that_begins_there() {
        // The server measures the way itself: its metres are a few off.
        val streets = listOf(RouteStreetDto(0, "Mill Street"), RouteStreetDto(306, "River Road"), RouteStreetDto(594), RouteStreetDto(900, "Mill Street"))
        val f = WayFollower(encode(block), streets, setOf("River Road"))
        assertEquals(listOf("River Road", null, "Mill Street"), f.turns.map { it.street })
        f.go(listOf(at(0.0, 0.0), at(200.0, 0.0)))
        assertEquals("River Road", f.state.next?.street)
        assertEquals(setOf("River Road"), f.state.saves)
        assertTrue(WayFollower(encode(block)).turns.all { it.street == null })
    }

    @Test
    fun a_loop_run_the_other_way_round_turns_with_you() {
        val streets = listOf(RouteStreetDto(0, "Mill Street"), RouteStreetDto(306, "River Road"), RouteStreetDto(594), RouteStreetDto(900, "Harbour Lane"))
        val f = WayFollower(encode(block), streets, setOf("River Road"))
        val cues = f.go(listOf(at(0.0, 0.0), at(0.0, 150.0)))
        assertTrue(cues.isEmpty(), "never off it: $cues")
        assertTrue(f.state.alongM!! in 140.0..150.0, "${f.state.alongM}")
        assertEquals(listOf(Turn.LEFT to null, Turn.LEFT to "River Road", Turn.LEFT to "Mill Street"), f.turns.map { it.turn to it.street })
        f.go(block.reversed().drop(1).let { listOf(at(0.0, 150.0)) + it } + at(0.0, 0.0))
        assertTrue(f.state.done)
        assertEquals(setOf("River Road"), f.state.saves)
        // A run to race has its times one way only.
        val race = WayFollower(encode(block))
        race.go(listOf(at(0.0, 0.0), at(0.0, 150.0)))
        assertFalse(race.back)
    }

    @Test
    fun another_street_is_off_the_route_and_a_later_part_of_it_is_on_it_again() {
        val f = WayFollower(encode(block))
        f.go(listOf(at(0.0, 0.0), at(150.0, 0.0)))
        // Straight across the middle, to the other side.
        val cues = f.go(listOf(at(150.0, 0.0), at(150.0, 300.0), at(100.0, 300.0)))
        assertEquals(listOf(WayCue.Off, WayCue.On), cues.take(2))
        assertFalse(f.state.off)
        assertTrue(f.state.alongM!! in 740.0..810.0, "${f.state.alongM}")
    }

    @Test
    fun there_and_back_on_one_street_turns_around_at_its_end() {
        val line = listOf(at(0.0, 0.0), at(400.0, 0.0), at(0.0, 0.0))
        val f = WayFollower(encode(line))
        assertEquals(listOf(Turn.BACK), f.turns.map { it.turn })
        val cues = f.go(line)
        assertEquals(listOf(WayCue.Now(Turn.BACK), WayCue.Done), cues.drop(1), "$cues")
    }

    @Test
    fun before_the_route_nothing_is_said_and_a_long_bend_is_no_turn() {
        val f = WayFollower(encode(block))
        assertTrue(f.move(at(-300.0, -300.0).first, at(-300.0, -300.0).second, 3.0).isEmpty())
        assertNull(f.state.alongM)
        val bend = (0..30).map { a -> at(200 * kotlin.math.sin(a * 3 * PI / 180), 200 - 200 * cos(a * 3 * PI / 180)) }
        assertTrue(WayFollower(encode(bend)).turns.isEmpty())
        assertNull(WayFollower.of(""))
    }
}
