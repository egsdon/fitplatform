package io.streethold.shared

import io.streethold.domain.CalendarSnapshot
import io.streethold.domain.PlanSummary
import io.streethold.shared.home.FirstTab
import io.streethold.shared.home.runsPlan
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
    fun `the first tab is Plan while a plan runs and Home without one`() = runTest {
        assertTrue(runsPlan(kept(planSummary), today))
        assertFalse(runsPlan(kept(null), today))
    }

    @Test
    fun `the page knows better than what was kept`() = runTest {
        val tab = FirstTab(kept(planSummary))
        assertNull(tab.onPlan.value)
        tab.look(today)
        assertEquals(true, tab.onPlan.value)
        tab.now(onPlan = false)
        tab.look(today)
        assertEquals(false, tab.onPlan.value)
        tab.forget()
        assertNull(tab.onPlan.value, "the next account starts anew")
    }

    @Test
    fun `a plan that is over is not running`() = runTest {
        assertTrue(runsPlan(kept(planSummary.copy(endDate = today)), today), "its last day")
        assertFalse(runsPlan(kept(planSummary.copy(endDate = today.minus(DatePeriod(days = 1)))), today))
    }

    @Test
    fun `a new week that was not looked at yet changes nothing`() = runTest {
        assertFalse(runsPlan(kept(null, on = today.minus(DatePeriod(days = 9))), today))
    }

    @Test
    fun `a new phone starts with the plan`() = runTest {
        assertTrue(runsPlan(FakeTraining(), today))
    }
}
