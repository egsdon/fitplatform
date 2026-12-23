package io.fitplatform.shared

import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.rank.WeekBook
import io.fitplatform.shared.rank.WeekOver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class WeekOverTest {
    private val monday = LocalDate(2026, 12, 14)
    private val runs = arrayOf(
        aRun("before", "2026-12-10T07:00:00Z"),
        aRun("mon", "2026-12-14T07:00:00Z"),
        aRun("sun", "2026-12-20T07:00:00Z").copy(distanceM = 10_000.0),
        aRun("after", "2026-12-21T07:00:00Z"),
    )

    @Test
    fun aWeekHasItsOwnRunsAndTheOnesBefore() {
        val week = WeekOver.of(runs.toList(), monday, TimeZone.UTC)!!
        assertEquals(2, week.runs)
        assertEquals(listOf(5600.0, 0.0, 0.0, 0.0, 0.0, 0.0, 10_000.0), week.days)
        assertEquals("sun", week.longest.id)
        assertEquals(5600.0, week.before)
        assertNull(WeekOver.of(runs.toList(), LocalDate(2026, 11, 2), TimeZone.UTC))
    }

    @Test
    fun itIsNewsUntilSeenOrUntilThursday() = runTest {
        var now = Instant.parse("2026-12-21T09:00:00Z")
        var seen: LocalDate? = null
        val book = WeekBook(
            FakeActivities(*runs),
            object : ReminderSettings {
                override fun read() = MorningReminder()
                override fun save(reminder: MorningReminder) = Unit
                override fun weekSeen() = seen
                override fun seeWeek(monday: LocalDate?) { seen = monday }
            },
            object : Clock { override fun now() = now }, { TimeZone.UTC },
        )
        assertEquals(monday, book.news().first()?.monday)
        now = Instant.parse("2026-12-24T09:00:00Z")
        assertNull(book.news().first())
        now = Instant.parse("2026-12-22T09:00:00Z")
        // An older week that was opened says nothing about this one.
        book.see(LocalDate(2026, 12, 7))
        assertNull(seen)
        book.see(monday)
        assertEquals(monday, seen)
        assertNull(book.news().first())
    }
}
