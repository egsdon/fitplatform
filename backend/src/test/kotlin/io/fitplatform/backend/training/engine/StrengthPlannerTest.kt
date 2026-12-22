package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.workout.WorkoutValidation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

class StrengthPlannerTest {
    private val monday = LocalDate(2027, 1, 4)
    private fun day(week: Int, iso: Int) = monday.plus(week * 7 + iso - 1, DateTimeUnit.DAY)

    /** Tuesday hard, Thursday and Saturday easy, Sunday long. */
    private fun runs(weeks: Int) = (0..<weeks).flatMap {
        listOf(day(it, 2) to RunLoad.HARD, day(it, 4) to RunLoad.EASY, day(it, 6) to RunLoad.EASY, day(it, 7) to RunLoad.LONG)
    }.toMap()

    private fun plan(
        phases: List<WeekPhase>, perWeek: Int, rest: Set<Int> = setOf(1, 3, 5), runs: Map<LocalDate, RunLoad> = runs(phases.size),
        race: LocalDate? = null, from: LocalDate = monday, kept: List<LocalDate> = emptyList(),
    ) = StrengthPlanner.plan(phases.mapIndexed { i, p -> day(i, 1) to p }, runs, rest, perWeek, from, day(phases.size - 1, 7), race, kept)

    @Test
    fun `on run days when the others are for rest, and never the day before the long run`() {
        val days = plan(listOf(WeekPhase.BASE, WeekPhase.BUILD), 2)
        assertEquals(listOf(day(0, 2), day(0, 4), day(1, 2), day(1, 4)), days.map { it.date })
        assertEquals(listOf("Strength: squats", "Strength: lunges"), days.map { it.workout.name }.distinct())
        assertTrue(days.all { WorkoutValidation.validate(it.workout).isEmpty() })
    }

    @Test
    fun `a day without a run comes first, but one day stays free`() {
        assertEquals(listOf(day(0, 3), day(0, 5)), plan(listOf(WeekPhase.BASE), 2, rest = emptySet()).map { it.date })
        val six = (1..6).associate { day(0, it) to RunLoad.EASY }
        assertTrue(plan(listOf(WeekPhase.BASE), 2, rest = emptySet(), runs = six).none { it.date == day(0, 7) })
    }

    @Test
    fun `once a week late in the plan, and nothing the week before the race`() {
        val phases = listOf(WeekPhase.BUILD, WeekPhase.RECOVERY, WeekPhase.PEAK, WeekPhase.TAPER, WeekPhase.RACE)
        val race = day(4, 3)
        val days = plan(phases, 2, race = race)
        assertEquals(listOf(2, 1, 1, 1, 0), phases.indices.map { w -> days.count { monday.daysUntil(it.date) / 7 == w } })
        assertTrue(days.all { it.date.daysUntil(race) > 7 })
        assertEquals(emptyList(), plan(phases, 0))
    }

    @Test
    fun `starts at a day, and counts what is already there`() {
        val days = plan(listOf(WeekPhase.BASE, WeekPhase.BASE), 2, from = day(0, 3), kept = listOf(day(0, 2)))
        assertEquals(listOf(day(0, 4), day(1, 2), day(1, 4)), days.map { it.date })
        assertTrue(days.zipWithNext().all { (a, b) -> a.date.daysUntil(b.date) >= StrengthPlanner.APART })
        assertTrue(days.none { it.date.dayOfWeek.isoDayNumber in setOf(1, 3, 5) })
    }
}
