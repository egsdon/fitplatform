package io.fitplatform.contracts

import io.fitplatform.contracts.rank.PointRun
import io.fitplatform.contracts.rank.Points
import io.fitplatform.contracts.rank.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus

class PointsTest {
    private fun day(on: String) = LocalDate.parse(on)
    private fun run(on: String, minutes: Int) = PointRun(day(on), minutes)

    @Test
    fun a_run_counts_for_four_weeks_across_the_new_year_too() {
        val p = Points(listOf(run("2026-12-20", 30), run("2026-12-20", 10), run("2027-01-03", 50)))
        assertEquals(listOf(0, 40, 40, 90, 90, 50), listOf("2026-12-19", "2026-12-20", "2027-01-02", "2027-01-03", "2027-01-16", "2027-01-17").map { p.on(day(it)) })
        assertEquals(40, p.week(day("2026-12-20")), "a Sunday, with its own week only")
        assertEquals(0, p.week(day("2027-01-02")))
        assertEquals(50, p.week(day("2027-01-03")))
    }

    @Test
    fun the_most_there_was_stays_with_the_day_it_was_first_reached() {
        val p = Points(listOf(run("2026-08-01", 100), run("2026-08-28", 20), run("2026-10-20", 30), run("2026-10-30", 90)))
        assertEquals(120, p.most())
        assertEquals(day("2026-08-28"), p.firstWith(120))
        assertEquals(day("2026-08-01"), p.firstWith(1))
        assertNull(p.firstWith(121))
        assertNull(Points(emptyList()).most())
        assertEquals(day("2026-12-21"), Points.monday(day("2026-12-27")))
    }

    @Test
    fun a_rank_stays_until_a_week_without_running() {
        // The long run of 1 December counts for the last time on the 28th.
        val p = Points(listOf(run("2026-12-01", 200), run("2026-12-27", 30)))
        assertEquals(230 to 30, p.on(day("2026-12-28")) to p.on(day("2026-12-29")))
        assertEquals(listOf(230, 230, 230, 30), listOf("2026-12-28", "2026-12-29", "2027-01-03", "2027-01-04").map { p.held(day(it)) })
        assertEquals(0, p.held(day("2027-01-24")))
        assertEquals(0, Points(emptyList()).held(day("2026-12-28")))
    }

    @Test
    fun a_short_run_a_week_does_not_keep_a_rank_for_ever() {
        val p = Points(listOf(run("2026-10-01", 200)) + (1..12).map { PointRun(day("2026-10-01").plus(DatePeriod(days = 7 * it)), 10) })
        // 200 and three short ones on 28 October, and four weeks later only short ones.
        assertEquals(230 to 40, p.held(day("2026-11-24")) to p.held(day("2026-11-25")))
    }

    @Test
    fun a_season_is_a_quarter_of_the_year() {
        assertEquals(LocalDate(2026, 12, 31), Season.of(LocalDate(2026, 11, 5)).last)
        assertTrue(LocalDate(2027, 3, 31) in Season.of(LocalDate(2026, 12, 31)).next)
    }

    @Test
    fun a_drive_or_a_moment_is_no_run() {
        val at = LocalDateTime(2026, 12, 21, 7, 30)
        assertEquals(PointRun(at.date, 25), PointRun.of(at, 1_510.0, 2_000.0, 2.0))
        // 5:00 a kilometre is worth 1.3 a minute, 3:15 and faster 2; 6:30 and slower, or unknown, 1.
        assertEquals(listOf(30, 30, 39, 60, 60), listOf(null, 1000.0 / 420, 1000.0 / 300, 1000.0 / 195, 6.0).map { PointRun.worth(30, it) })
        assertEquals(33, PointRun.of(at, null, 2_000.0, null)!!.minutes)
        assertNull(PointRun.of(at, 1_500.0, 1_500.0, 9.0))
        assertNull(PointRun.of(at, 40.0, 50.0, 3.0))
    }
}
