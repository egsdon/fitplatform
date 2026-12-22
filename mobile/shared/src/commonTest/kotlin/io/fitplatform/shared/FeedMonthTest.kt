package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.activities.FeedMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class FeedMonthTest {
    private val runs = listOf(
        aRun("november", "2026-11-30T08:00:00Z").copy(distanceM = 9_000.0),
        aRun("a", "2026-12-02T08:00:00Z").copy(distanceM = 5_000.0),
        aRun("b", "2026-12-02T17:00:00Z").copy(distanceM = 5_000.0),
        aRun("c", "2026-12-10T08:00:00Z").copy(distanceM = 5_000.0),
        aRun("ride", "2026-12-11T08:00:00Z").copy(distanceM = 40_000.0, sport = Sport.CYCLING),
    )

    private fun month(sport: Sport?, today: LocalDate = LocalDate(2026, 12, 22)) = FeedMonth.of(runs, sport, today, TimeZone.UTC, UnitSystem.METRIC)

    @Test
    fun aMonthIsItsRunsWithADotForEachDay() {
        val m = month(null)
        assertEquals("15 km", m.title.english())
        assertEquals("3 runs in December", m.line.english())
        assertEquals(listOf(1.5f / 31 to 1f, 9.5f / 31 to 0.5f), m.days.map { it.at to it.size })
        assertEquals(21.5f / 31, m.today)
    }

    @Test
    fun anotherSportCountsItselfAndAnEmptyMonthSaysSo() {
        assertEquals("40 km" to "1 in December", month(Sport.CYCLING).let { it.title.english() to it.line.english() })
        assertEquals("February" to "No runs yet", month(null, LocalDate(2028, 2, 1)).let { it.title.english() to it.line.english() })
        assertEquals(0.5f / 29, month(null, LocalDate(2028, 2, 1)).today)
        assertEquals(0.5f / 28, month(null, LocalDate(2027, 2, 1)).today)
    }
}
