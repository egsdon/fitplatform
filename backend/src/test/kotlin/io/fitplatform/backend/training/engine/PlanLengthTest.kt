package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanLengthReason
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanLengthTest {
    private val hour = 3600
    private val fiveK2205 = RunningFitness.fromPerformance(5000.0, 1325.0)

    private fun half(target: Int?, now: RunningFitness? = fiveK2205, weekly: Int = 4 * hour, longest: Int = 90 * 60) =
        PlanLength.of(PlanGoal.HALF_MARATHON, target, now, weekly, longest)

    @Test
    fun `a target far from today's running takes most of a year, a near one the usual weeks`() {
        val hard = half(5400)
        assertEquals(PlanLengthReason.TARGET, hard.reason)
        assertTrue(hard.weeks in 32..38, "1:30 from a 22:05 5K: ${hard.weeks} weeks")
        assertEquals(PlanLengthDto(12, PlanLengthReason.USUAL), half(6300), "1:45 is within reach")
        assertEquals(PlanLengthDto(51, PlanLengthReason.TOO_FAR), half(4500))
        assertTrue(half(5700).weeks < hard.weeks)
    }

    @Test
    fun `little running needs longer whatever the target`() {
        val little = half(null, weekly = 0, longest = 0)
        assertEquals(PlanLengthReason.VOLUME, little.reason)
        assertTrue(little.weeks in 16..24, "${little.weeks}")
        assertEquals(PlanLengthDto(12, PlanLengthReason.USUAL), half(null))
        assertEquals(16, PlanLength.of(PlanGoal.MARATHON, null, null, 6 * hour, 3 * hour).weeks)
    }

    @Test
    fun `without a run to judge by it says so`() {
        assertEquals(PlanLengthDto(12, PlanLengthReason.UNKNOWN_LEVEL), half(5400, now = null))
    }

    @Test
    fun `the longest answer still makes a plan, with its last part as long as ever`() {
        val start = LocalDate(2026, 12, 23)
        val inputs = PlanInputs(
            goal = PlanGoal.HALF_MARATHON, startDate = start, raceDate = PlanGenerator.monday(start).plus(52 * 7 - 1, DateTimeUnit.DAY),
            currentWeeklySeconds = 3 * hour, longestRecentRunSeconds = 75 * 60, runDaysPerWeek = 4, targetTimeSeconds = 5400,
        )
        assertEquals(emptyList(), PlanGenerator.validate(inputs))
        val plan = PlanGenerator.generate(inputs)
        assertEquals(52, plan.weeks.size)
        val phases = PlanGenerator.phases(PlanGoal.HALF_MARATHON, 52)
        assertEquals(WeekPhase.BASE, phases[35 - 1].takeIf { it != WeekPhase.RECOVERY } ?: phases[35])
        assertTrue(phases.count { it == WeekPhase.PEAK } <= PlanGenerator.MAX_PEAK_WEEKS)
    }
}
