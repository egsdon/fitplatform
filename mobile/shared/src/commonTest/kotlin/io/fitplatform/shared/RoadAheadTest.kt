package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.record.RaceState
import io.fitplatform.shared.record.RecordPhase
import io.fitplatform.shared.record.RecordState
import io.fitplatform.shared.record.RoadAhead
import io.fitplatform.shared.record.Turn
import io.fitplatform.shared.record.WayState
import io.fitplatform.shared.record.WayTurn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What stands on the road while one runs. */
class RoadAheadTest {
    private fun run(m: Double) = RecordState(phase = RecordPhase.RUNNING, distanceM = m, timerMs = (m / 3 * 1000).toLong(), speedMps = 3.0)
    private fun of(s: RecordState, units: UnitSystem = UnitSystem.METRIC) = RoadAhead.of(s, units)

    @Test
    fun the_next_stone_comes_nearer_and_then_the_one_after_it() {
        assertEquals(4, of(run(3_420.0)).stone)
        assertEquals(0.58f, of(run(3_420.0)).stoneIn, 0.001f)
        assertEquals(1, of(run(0.0)).stone)
        assertEquals(6, of(run(5_000.0)).stone, "the fifth is passed")
        assertEquals(3, of(run(3_420.0), UnitSystem.IMPERIAL).stone)
    }

    @Test
    fun on_a_treadmill_the_road_moves_with_the_time_and_counts_nothing() {
        val s = RecordState(phase = RecordPhase.RUNNING, indoor = true, timerMs = 60_000)
        assertTrue(of(s).speed > 0)
        assertEquals(0f, of(s.copy(phase = RecordPhase.PAUSED)).speed)
        assertNull(of(s).stone)
    }

    @Test
    fun the_one_you_race_is_a_light_ahead_or_behind() {
        fun light(aheadS: Double?, done: Boolean = false) = of(run(2_000.0).copy(race = RaceState("Ana", fromMs = 0, aheadS = aheadS, done = done))).rivalIn
        // Ten seconds at 3 m/s are thirty metres.
        assertEquals(30f, light(-10.0)!!, 0.01f)
        assertEquals(-30f, light(10.0)!!, 0.01f)
        assertNull(light(null), "not on the way yet")
        assertNull(light(10.0, done = true))
        assertNull(of(run(2_000.0)).rivalIn)
    }

    @Test
    fun the_road_bends_as_a_turn_comes_near() {
        fun bend(turn: Turn, inM: Double, off: Boolean = false) = of(run(500.0).copy(way = WayState("", 5_000.0, alongM = 500.0, off = off, next = WayTurn(500 + inM, turn)))).bend
        assertEquals(0f, bend(Turn.RIGHT, 200.0))
        assertTrue(bend(Turn.RIGHT, 60.0) in 0.3f..0.7f)
        assertEquals(1f, bend(Turn.RIGHT, 0.0))
        assertEquals(-1f, bend(Turn.LEFT, 0.0))
        assertEquals(0f, bend(Turn.BACK, 0.0), "one doesn't see behind oneself")
        assertEquals(0f, bend(Turn.LEFT, 10.0, off = true))
        assertEquals(0f, of(run(500.0)).bend)
    }

    @Test
    fun the_road_moves_as_fast_as_one_runs_and_stands_on_a_pause() {
        assertEquals(3f, of(run(500.0)).speed)
        assertEquals(0f, of(run(500.0).copy(phase = RecordPhase.PAUSED)).speed)
        assertEquals(0f, of(run(500.0).copy(speedMps = null)).speed)
    }
}
