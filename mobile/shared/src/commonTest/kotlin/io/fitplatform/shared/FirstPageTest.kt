package io.fitplatform.shared

import io.fitplatform.domain.CalendarSnapshot
import io.fitplatform.domain.PlanSummary
import io.fitplatform.shared.home.opensOnPlan
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

class FirstPageTest {
    private val today = LocalDate(2026, 12, 28)

    /** What the phone kept of the plan the last time it looked, on [on]. */
    private fun kept(plan: PlanSummary?, on: LocalDate = today) = object : FakeTraining() {
        override suspend fun cachedCalendar(from: LocalDate, to: LocalDate): CalendarSnapshot? =
            if (on in from..to) CalendarSnapshot(null, plan, emptyList(), Instant.parse("2026-12-28T00:00:00Z")) else null
    }

    @Test
    fun `it opens on Plan while a plan runs and on the town without one`() = runTest {
        assertTrue(opensOnPlan(kept(planSummary), today))
        assertFalse(opensOnPlan(kept(null), today))
    }

    @Test
    fun `a plan that is over is not running`() = runTest {
        assertTrue(opensOnPlan(kept(planSummary.copy(endDate = today)), today), "its last day")
        assertFalse(opensOnPlan(kept(planSummary.copy(endDate = today.minus(DatePeriod(days = 1)))), today))
    }

    @Test
    fun `a new week that was not looked at yet changes nothing`() = runTest {
        assertFalse(opensOnPlan(kept(null, on = today.minus(DatePeriod(days = 9))), today))
    }

    @Test
    fun `a new phone starts with the plan`() = runTest {
        assertTrue(opensOnPlan(FakeTraining(), today))
    }
}
