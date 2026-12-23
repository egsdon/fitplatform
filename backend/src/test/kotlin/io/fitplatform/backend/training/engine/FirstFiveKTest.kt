package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.expandedSteps
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

class FirstFiveKTest {
    private val inputs = PlanInputs(
        goal = PlanGoal.FIRST_FIVE_K, startDate = LocalDate(2027, 1, 7), currentWeeklySeconds = 0, longestRecentRunSeconds = 0, runDaysPerWeek = 3,
        restDays = setOf(DayOfWeek.MONDAY),
    )

    @Test
    fun `27 sessions, never two days in a row, however the first week falls`() {
        for (day in 4..10) {
            val plan = PlanGenerator.generate(inputs.copy(startDate = LocalDate(2027, 1, day)))
            val days = plan.days.filter { it.kind == DayKind.WORKOUT }
            assertEquals(27, days.size)
            assertEquals(plan.endDate, days.last().date)
            assertTrue(days.none { it.date.dayOfWeek == DayOfWeek.MONDAY || it.date < plan.startDate })
            assertTrue(days.zipWithNext().all { (a, b) -> a.date.daysUntil(b.date) >= 2 })
            assertTrue(plan.weeks.size in 9..10)
        }
    }

    @Test
    fun `it runs a little more each week, without a pace or a pulse to hold, and ends with 5 km`() {
        val workouts = PlanGenerator.generate(inputs).days.mapNotNull { it.workout }
        fun pieces(i: Int) = workouts[i].expandedSteps().filter { it.intent == StepIntent.ACTIVE }.map { (it.duration as StepDuration.Time).seconds }
        assertEquals(List(8) { 60 }, pieces(0))
        val weeks = (0 until 26).chunked(3)
        // The longest piece grows every week; the running in all grows too, until the walks are gone.
        val longest = weeks.map { w -> w.maxOf { pieces(it).max() } }
        assertTrue(longest.zipWithNext().all { (a, b) -> b > a }, "$longest")
        val sums = weeks.take(7).map { w -> w.maxOf { pieces(it).sum() } }
        assertTrue(sums.zipWithNext().all { (a, b) -> b > a && b <= a * 1.35 }, "$sums")
        assertTrue(workouts.flatMap { it.expandedSteps() }.all { it.target == StepTarget.Open })
        assertTrue(workouts.all { it.expandedSteps().first().notes == WorkoutStep.WALK })
        assertEquals("Your first 5K", workouts.last().name)
        assertEquals(StepDuration.Distance(5_000), workouts.last().expandedSteps()[1].duration)
    }

    @Test
    fun `it takes three runs a week and needs no number of weeks`() {
        assertEquals(emptyList(), PlanGenerator.validate(inputs))
        assertEquals("runDaysPerWeek", PlanGenerator.validate(inputs.copy(runDaysPerWeek = 4)).single().field)
    }
}
