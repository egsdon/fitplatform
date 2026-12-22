package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.Place
import io.fitplatform.shared.calendar.Pacing
import io.fitplatform.shared.calendar.Race
import io.fitplatform.shared.calendar.nearest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class RaceTest {
    @Test
    fun anEvenRaceIsAtItsPaceAllTheWayAndEndsOnTheTarget() {
        val s = Race.splits(10_000, 3000, Pacing.EVEN, UnitSystem.METRIC)
        assertEquals(10, s.size)
        assertEquals(List(10) { 300 }, s.map { it.secondsPerKm })
        assertEquals(1500, s[4].clock)
        assertEquals(3000, s.last().clock)
        assertEquals(listOf(true), s.map { it.finish }.takeLast(1))
    }

    @Test
    fun aFasterFinishStartsSlowerAndEndsOnTheSameTarget() {
        val s = Race.splits(21_097, 5400, Pacing.FASTER_FINISH, UnitSystem.METRIC)
        assertEquals(22, s.size, "21 kilometres and the finish")
        assertEquals(5400, s.last().clock)
        assertTrue(s.first().secondsPerKm > 256 && s.last().secondsPerKm < 256)
        s.zipWithNext().forEach { (a, b) -> assertTrue(b.secondsPerKm <= a.secondsPerKm) }
    }

    @Test
    fun aLongRaceNamesEveryFifthMarkAndTheFinish() {
        val km = Race.shown(Race.splits(42_195, 12_600, Pacing.EVEN, UnitSystem.METRIC))
        assertEquals(listOf(5, 10, 15, 20, 25, 30, 35, 40, 42), km.map { (it.meters / 1000).toInt() })
        val miles = Race.splits(21_097, 5400, Pacing.EVEN, UnitSystem.IMPERIAL)
        assertEquals(14, miles.size)
        assertEquals(3, Race.shown(miles).size)
        assertEquals(5, Race.splits(5_000, 1500, Pacing.EVEN, UnitSystem.METRIC).size)
    }

    @Test
    fun eachDayOfRaceWeekHasATip() {
        TrainingGoal.entries.forEach { goal -> assertTrue((0..6).all { Race.tip(it, goal) != null }) }
        assertEquals(null, Race.tip(7, TrainingGoal.MARATHON))
        assertTrue(Race.tip(2, TrainingGoal.FIVE_K) != Race.tip(2, TrainingGoal.HALF_MARATHON), "only a long race needs more on the plate")
    }

    @Test
    fun aFingerPicksTheNearestMark() {
        val s = Race.splits(10_000, 3000, Pacing.EVEN, UnitSystem.METRIC)
        assertEquals(0, nearest(s, 0f))
        assertEquals(4, nearest(s, 0.52f))
        assertEquals(9, nearest(s, 1.2f))
    }

    @Test
    fun theSunComesUpAsTheRaceGetsNearer() {
        val race = LocalDate(2027, 4, 18)
        val plan = planSummary.copy(startDate = LocalDate(2027, 1, 18), raceDate = race)
        assertEquals(0f, Race.progress(plan, LocalDate(2027, 1, 1)))
        assertEquals(0.5f, Race.progress(plan, LocalDate(2027, 3, 4)), 0.01f)
        assertEquals(1f, Race.progress(plan, race))
        fun sun(p: Float) = Race.sky(race, p, TimeZone.of("Europe/Belgrade"), Place.around(42.7, 21.2), null, true).time.sun
        assertTrue(sun(0f) < 0f, "dark as the plan starts")
        assertTrue(sun(1f) > 0f, "up on the day")
    }
}
