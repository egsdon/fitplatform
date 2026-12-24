package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRunnerDto
import io.fitplatform.contracts.rank.Season
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.progress.YearPoster
import io.fitplatform.shared.rank.Rank
import io.fitplatform.shared.rank.RankBook
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.rank.RankTier
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.rank.SeasonBook
import io.fitplatform.shared.rank.TownRankMath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class RankTest {
    private val today = LocalDate(2026, 12, 23)

    private fun run(day: String, minutes: Int, km: Double = minutes / 6.0, sport: Sport = Sport.RUNNING, hr: Int? = null) = ActivitySummary(
        id = "$day$minutes", sport = sport, subSport = null, name = "Run", startAt = Instant.parse("${day}T07:00:00Z"), utcOffsetS = 0,
        elapsedS = minutes * 60.0 + 300, movingS = minutes * 60.0 + 20, distanceM = km * 1000, avgSpeedMps = null, avgHr = hr, totalAscentM = null, trainingLoad = null, polyline = null,
    )

    private fun of(vararg runs: ActivitySummary) = RankMath.of(runs.toList(), today, TimeZone.UTC)

    @Test
    fun each_minute_of_the_last_four_weeks_is_a_point() {
        // The first day that still counts, the day before it, and a ride.
        val r = of(run("2026-11-26", 100), run("2026-11-25", 500), run("2026-12-23", 90), run("2026-12-20", 300, sport = Sport.CYCLING))
        assertEquals(190, r.points)
        assertEquals(Rank(RankTier.SILVER, 3, 180), r.rank)
        assertEquals(Rank(RankTier.SILVER, 2, 260), r.next)
        assertEquals(10f / 80, r.share)
        assertEquals(LocalDate(2026, 12, 24), r.dropsOn, "without the oldest run it is Bronze")
        assertEquals(12, r.weeks.size)
        assertEquals(190, r.weeks.last().points)
        assertEquals(500 + 100, r.weeks[10].points)
    }

    @Test
    fun a_season_that_ended_is_news_until_its_page_was_opened() = runTest {
        var saved: LocalDate? = null
        val settings = object : ReminderSettings {
            override fun read() = MorningReminder()
            override fun save(reminder: MorningReminder) = Unit
            override fun seasonSeen() = saved
            override fun seeSeason(start: LocalDate?) { saved = start }
        }
        var day = "2027-01-01"
        val repo = FakeActivities(run("2026-12-20", 100, km = 15.0), run("2026-10-02", 200, km = 30.0), run("2027-01-01", 60), run("2026-09-25", 900))
        fun book() = SeasonBook(repo, settings, clock = object : Clock { override fun now() = Instant.parse("${day}T12:00:00Z") }, zone = { TimeZone.UTC })
        val over = book().news().first()!!
        assertEquals(LocalDate(2026, 10, 1), over.season.start)
        assertEquals(2 to 45_000.0, over.runs to over.meters)
        assertEquals(Rank(RankTier.SILVER, 3, 180), over.rank)
        day = "2027-01-22"
        assertNull(book().news().first(), "three weeks on it is old")
        day = "2027-01-05"
        // An older season's page doesn't close this one's card.
        book().see(Season(LocalDate(2026, 7, 1)))
        assertEquals(over, book().news().first())
        book().see(over.season)
        assertNull(book().news().first())
    }

    @Test
    fun without_plus_ranks_are_no_news_and_with_it_the_climb_is() = runTest {
        val settings = object : ReminderSettings {
            override fun read() = MorningReminder()
            override fun save(reminder: MorningReminder) = Unit
        }
        val locked = MutableStateFlow(true)
        val repo = FakeActivities(run("2026-12-20", 100), run("2026-10-02", 200))
        fun at(day: String) = object : Clock { override fun now() = Instant.parse("${day}T12:00:00Z") }
        val ranks = RankBook(repo, settings, at("2026-12-23"), { TimeZone.UTC }, locked)
        val seasons = SeasonBook(repo, settings, at("2027-01-02"), { TimeZone.UTC }, locked)
        assertNull(ranks.climbed().first())
        assertNull(seasons.news().first())
        locked.value = false
        assertEquals(RankTier.BRONZE, ranks.climbed().first()?.rank?.tier, "what was run before counts at once")
        assertNotNull(seasons.news().first())
    }

    @Test
    fun a_season_ends_the_rank_and_keeps_its_best() {
        val r = of(run("2026-12-20", 100), run("2026-09-20", 500), run("2026-09-25", 50), run("2025-05-05", 1))
        assertEquals(LocalDate(2027, 1, 1), r.dropsOn)
        assertTrue(r.dropsWithSeason)
        assertEquals(RankTier.GOLD, r.best!!.rank.tier)
        assertEquals(listOf(LocalDate(2026, 7, 1) to RankTier.GOLD, LocalDate(2025, 4, 1) to RankTier.BRONZE), r.past.map { it.season.start to it.rank.tier })
        assertEquals(listOf("Jul to Sep", "Apr to Jun 2025"), r.past.map { RankWords.season(it.season, 2026).english() })
        val fresh = RankMath.of(listOf(run("2026-12-20", 100)), LocalDate(2027, 1, 1), TimeZone.UTC)
        assertNull(fresh.rank)
        assertEquals(LocalDate(2026, 10, 1), fresh.past.single().season.start)
    }

    @Test
    fun without_a_run_there_is_no_rank_and_the_top_has_nothing_after_it() {
        val none = of(run("2026-10-01", 600))
        assertNull(none.rank)
        assertNull(none.dropsOn)
        assertEquals(RankTier.BRONZE, none.next!!.tier)
        val top = of(run("2026-12-01", 1900))
        assertEquals(RankTier.LEGEND to null, top.rank!!.tier to top.rank!!.division)
        assertNull(top.next)
        assertEquals(1f, top.share)
        assertEquals(LocalDate(2026, 12, 29), top.dropsOn)
        assertTrue(RankMath.LADDER.zipWithNext().all { (a, b) -> a.from < b.from })
    }

    @Test
    fun runners_with_the_same_points_share_a_place_and_yours_are_the_phones() {
        val t = TownRankDto("Belgrade", true, listOf(TownRunnerDto("Ana", 300), TownRunnerDto("Ben", 200), TownRunnerDto("You", 100, you = true), TownRunnerDto("Cleo", 50)))
        assertEquals(listOf(1 to "Ana", 2 to "Ben", 2 to "You", 4 to "Cleo"), TownRankMath.places(t, 200).map { it.place to it.runner.name })
        assertEquals("You", TownRankMath.places(t, 400).first().runner.name)
    }

    @Test
    fun a_poster_has_as_large_squares_as_fit() {
        assertEquals(1, YearPoster.columns(1, 360f, 384f))
        assertEquals(3, YearPoster.columns(9, 360f, 384f))
        val c = YearPoster.columns(100, 360f, 384f)
        assertEquals(10, c)
        assertNull(YearPoster.of(emptyList()))
    }
}
