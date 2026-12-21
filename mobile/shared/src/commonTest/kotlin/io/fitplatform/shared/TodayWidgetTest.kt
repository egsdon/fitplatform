package io.fitplatform.shared

import io.fitplatform.domain.Volume
import io.fitplatform.shared.widget.TodayCard
import io.fitplatform.shared.widget.TodayWidget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class TodayWidgetTest {
    private val monday = LocalDate(2026, 12, 14)
    private val tuesday = LocalDate(2026, 12, 15)

    /** Tuesday 15 December, 11:00 in Belgrade. */
    private val clock = object : Clock { override fun now() = Instant.parse("2026-12-15T10:00:00Z") }

    private suspend fun card(training: FakeTraining): TodayCard =
        TodayWidget(training, clock = clock, zone = { TimeZone.of("Europe/Belgrade") }, words = { it.english() }).card()

    @Test
    fun todaysWorkoutLargeThenTheWeekAgainstItsPlan() = runTest {
        val training = FakeTraining().apply {
            saved[monday] = week(monday, workout("a", tuesday), workout("b", LocalDate(2026, 12, 17)))
                .copy(planned = Volume(9000, 30_000, true), actual = Volume(3600, 12_000, true))
        }
        val c = card(training)
        assertEquals("Today", c.heading)
        assertEquals("Easy run" to "5.4 km, about 30 min", c.title to c.line, "the words of the Today screen")
        assertEquals("12 km" to "11 to go", c.week to c.weekNote, "two runs of 5.4 km still to do")
        assertEquals(0.4f, c.progress)
    }

    @Test
    fun aRestDaySaysWhatIsNext() = runTest {
        val training = FakeTraining().apply {
            val w = week(monday, workout("b", LocalDate(2026, 12, 17)))
            saved[monday] = w.copy(days = w.days.map { if (it.date == tuesday) it.copy(restDay = true) else it })
        }
        val c = card(training)
        assertEquals("Rest day", c.title)
        assertTrue(c.line!!.startsWith("Next: ") && c.line.endsWith("Easy run, 5.4 km"), c.line)
        assertNull(c.progress, "no distance planned")
    }

    @Test
    fun aRunTodayWithoutAWorkoutIsTheDay() = runTest {
        val training = FakeTraining().apply {
            val w = week(monday)
            saved[monday] = w.copy(days = w.days.map { if (it.date == tuesday) it.copy(activities = listOf(aRun("r1", "2026-12-15T06:30:00Z"))) else it })
        }
        assertEquals("Run r1", card(training).title)
    }

    @Test
    fun nothingSavedSaysToOpenTheApp() = runTest {
        val c = card(FakeTraining())
        assertEquals("Not saved yet" to "Open FitPlatform once.", c.title to c.line)
        assertNull(c.week)
        assertNull(c.progress)
    }
}
