package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.FriendDto
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRunnerDto
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.shared.progress.YearPoster
import io.fitplatform.shared.rank.Rank
import io.fitplatform.shared.rank.RankBook
import io.fitplatform.shared.rank.RankMath
import io.fitplatform.shared.rank.RankTier
import io.fitplatform.shared.rank.RankWords
import io.fitplatform.shared.rank.TownRankMath
import io.fitplatform.shared.rank.friendRows
import io.fitplatform.shared.rank.townRows
import kotlin.test.Test
import kotlin.test.assertEquals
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
        val r = of(run("2026-11-26", 100), run("2026-11-25", 5), run("2026-12-23", 90), run("2026-12-20", 300, sport = Sport.CYCLING))
        assertEquals(190, r.points)
        assertEquals(Rank(RankTier.SILVER, 3, 180), r.rank)
        assertEquals(Rank(RankTier.SILVER, 2, 260), r.next)
        assertEquals(10f / 80, r.share)
        assertEquals(LocalDate(2026, 12, 31), r.dropsOn, "a week without running, and without the oldest run it is Bronze")
        assertEquals(12, r.weeks.size)
        assertEquals(190, r.weeks.last().points)
        assertEquals(5 + 100, r.weeks[10].points)
    }

    @Test
    fun a_rank_stays_until_a_week_without_running() {
        val r = of(run("2026-11-25", 500), run("2026-12-21", 30))
        assertEquals(30 to Rank(RankTier.GOLD, 3, 420), r.points to r.rank, "the points are what they are")
        assertEquals(Rank(RankTier.GOLD, 2, 540) to 0f, r.next to r.share)
        assertEquals(LocalDate(2026, 12, 29), r.dropsOn)
        assertEquals(r.rank, r.weeks.last().rank)
    }

    @Test
    fun others_see_the_rank_you_see() {
        val ana = FriendDto("a", "Ana", points = 30, weekPoints = 30, held = 530)
        assertEquals(RankWords.name(RankMath.at(530)), friendRows(listOf(ana), locked = false).single().rank)
        val town = TownRankDto("Rome", true, listOf(TownRunnerDto("Ana", 30, id = "a", held = 530), TownRunnerDto("You", 10, you = true)))
        val rows = townRows(town, mine = 40, held = 200, friends = emptyList())
        assertEquals(listOf("You" to 40, "Ana" to 30), rows.map { it.name to it.points }, "places go by the points")
        assertEquals(listOf(200, 530).map { RankWords.name(RankMath.at(it)) }, rows.map { it.rank })
        // From a server that doesn't say.
        assertEquals(40, TownRunnerDto("Ben", 40).held)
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
        assertNull(ranks.climbed().first())
        locked.value = false
        assertEquals(RankTier.BRONZE, ranks.climbed().first()?.rank?.tier, "what was run before counts at once")
    }

    @Test
    fun a_rank_goes_on_over_the_new_year_and_the_best_there_was_stays() {
        val runs = listOf(run("2026-12-20", 100), run("2026-09-20", 500), run("2026-09-25", 50))
        val r = of(*runs.toTypedArray())
        assertEquals(LocalDate(2027, 1, 17), r.dropsOn)
        assertEquals(RankTier.GOLD to LocalDate(2026, 9, 25), r.best!!.rank.tier to r.best!!.on)
        assertEquals(r.rank, RankMath.of(runs, LocalDate(2027, 1, 1), TimeZone.UTC).rank)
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
        val t = TownRankDto("Rome", true, listOf(TownRunnerDto("Ana", 300), TownRunnerDto("Ben", 200), TownRunnerDto("You", 100, you = true), TownRunnerDto("Cleo", 50)))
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
