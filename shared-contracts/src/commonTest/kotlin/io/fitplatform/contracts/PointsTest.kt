package io.fitplatform.contracts

import io.fitplatform.contracts.rank.Challenge
import io.fitplatform.contracts.rank.ChallengeKind
import io.fitplatform.contracts.rank.Challenges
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
    private val monday = Challenges.START
    private fun run(day: String, minutes: Int, hour: Int = 12) = PointRun(LocalDate.parse(day), hour, minutes)

    @Test
    fun challenges_ask_for_the_usual_week_and_no_more() {
        // Three days and 190 minutes a week for four weeks; the run before them says nothing.
        val before = (0..3).flatMap { w -> listOf(0 to 40, 2 to 60, 6 to 90).map { (d, m) -> PointRun(LocalDate(2026, 11, 23).plus(DatePeriod(days = 7 * w + d)), 12, m) } }
        val week = listOf(run("2026-12-21", 60), run("2026-12-23", 60, 18), run("2026-12-26", 80))
        assertEquals(
            listOf(
                Challenge(ChallengeKind.DAYS, 3, 3, LocalDate(2026, 12, 26)), Challenge(ChallengeKind.MINUTES, 190, 190, LocalDate(2026, 12, 26)),
                Challenge(ChallengeKind.LATE, 1, 1, LocalDate(2026, 12, 23)),
            ),
            Challenges.of(before + week + run("2026-11-22", 300), monday),
        )
        // The next week: the longest was 90 minutes, so 80 now; two runs on one day are one day.
        val next = Challenges.of(before + week + run("2026-12-28", 30, 7) + run("2026-12-28", 30, 17), LocalDate(2026, 12, 28))
        assertEquals(listOf(3 to 1, 80 to 30, 1 to 1), next.map { it.goal to it.done })
        assertEquals(listOf(null, null, LocalDate(2026, 12, 28)), next.map { it.doneOn })
    }

    @Test
    fun a_new_runner_gets_small_ones() {
        assertEquals(listOf(2, 40, 1), Challenges.of(emptyList(), monday).map { it.goal })
        assertEquals(LocalDate(2026, 12, 21), Challenges.monday(LocalDate(2026, 12, 27)))
        // Six weeks on, every kind was there.
        assertEquals(ChallengeKind.entries.toSet(), (0..5).flatMap { w -> Challenges.of(emptyList(), monday.plus(DatePeriod(days = 7 * w))).map { it.kind } }.toSet())
    }

    @Test
    fun a_challenge_adds_its_points_on_the_day_it_is_done_for_as_long_as_a_run() {
        val runs = listOf(run("2026-12-14", 10), run("2026-12-21", 30), run("2026-12-22", 30, 19))
        assertEquals(40, Points(runs, LocalDate(2026, 12, 21)).on(LocalDate(2026, 12, 21)), "nothing done yet, and none before the first week")
        // The second day, the 40 minutes and the evening.
        val p = Points(runs, LocalDate(2026, 12, 22))
        assertEquals(10 + 60 + 45, p.on(LocalDate(2026, 12, 22)))
        assertEquals(10 + 60 + 45, p.on(LocalDate(2026, 12, 31)))
        assertEquals(0, p.on(LocalDate(2027, 1, 1)), "a new season")
    }

    @Test
    fun a_season_keeps_the_most_there_was_and_the_next_starts_level() {
        val runs = listOf(run("2026-07-30", 50), run("2026-08-01", 100), run("2026-08-28", 20), run("2026-09-30", 40), run("2026-10-01", 30), run("2026-10-20", 30))
        val p = Points(runs, LocalDate(2026, 10, 20))
        assertEquals(120, p.on(LocalDate(2026, 8, 28)))
        assertEquals(40, p.on(LocalDate(2026, 9, 30)))
        assertEquals(30, p.on(LocalDate(2026, 10, 1)))
        assertEquals(listOf(LocalDate(2026, 10, 1) to 60, LocalDate(2026, 7, 1) to 150), p.bySeason().map { (s, most) -> s.start to most })
        assertEquals(LocalDate(2026, 12, 31), Season.of(LocalDate(2026, 11, 5)).last)
        assertTrue(LocalDate(2027, 3, 31) in Season.of(LocalDate(2026, 12, 31)).next)
    }

    @Test
    fun a_drive_or_a_moment_is_no_run() {
        val at = LocalDateTime(2026, 12, 21, 7, 30)
        assertEquals(PointRun(at.date, 7, 25), PointRun.of(at, 1_510.0, 2_000.0, 2.0))
        // 5:00 a kilometre is worth 1.3 a minute, 3:15 and faster 2; 6:30 and slower, or unknown, 1.
        assertEquals(listOf(30, 30, 39, 60, 60), listOf(null, 1000.0 / 420, 1000.0 / 300, 1000.0 / 195, 6.0).map { PointRun.worth(30, it) })
        assertEquals(33, PointRun.of(at, null, 2_000.0, null)!!.minutes)
        assertNull(PointRun.of(at, 1_500.0, 1_500.0, 9.0))
        assertNull(PointRun.of(at, 40.0, 50.0, 3.0))
    }
}
