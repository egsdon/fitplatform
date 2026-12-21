package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.trophies.Trophy
import io.fitplatform.shared.trophies.TrophyKind
import io.fitplatform.shared.trophies.TrophyMath
import io.fitplatform.shared.trophies.TrophyWords
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Instant

private fun run(id: String, at: String, km: Double, offsetS: Int? = null, sport: Sport = Sport.RUNNING, movingS: Double? = km * 330, climbed: Double? = null) =
    ActivitySummary(
        id = id, sport = sport, subSport = null, name = id, startAt = Instant.parse(at), utcOffsetS = offsetS,
        elapsedS = km * 360, movingS = movingS, distanceM = km * 1000, avgSpeedMps = 3.0, avgHr = null,
        totalAscentM = climbed, trainingLoad = null, polyline = null,
    )

class TrophiesTest {
    private val utc = TimeZone.UTC
    private fun List<Trophy>.of(kind: TrophyKind) = first { it.kind == kind }

    @Test
    fun aDistanceIsEarnedByTheFirstRunThatLongGiveOrTakeTheWatch() {
        val t = TrophyMath.all(
            listOf(
                run("short", "2026-03-01T07:00:00Z", 8.4),
                // A 10K race the watch measured a little short is still a 10K.
                run("race", "2026-04-12T08:00:00Z", 9.97),
                run("later", "2026-05-01T07:00:00Z", 12.0),
            ),
            utc, UnitSystem.METRIC,
        )
        val tenK = t.of(TrophyKind.TEN_K)
        assertEquals(LocalDate(2026, 4, 12), tenK.on)
        assertEquals("race", tenK.runId)
        // Not earned: how far along, from the longest run.
        val half = t.of(TrophyKind.HALF)
        assertFalse(half.earned)
        assertEquals(12_000.0, half.best)
        assertEquals(12_000f / 21_097.5f, half.share, 0.001f)
    }

    @Test
    fun theTimeOfDayIsWhereTheRunWas() {
        // 04:30 in UTC is 05:30 where it was run: an early bird. 20:30 in UTC is 21:30 there: a night owl.
        val t = TrophyMath.all(
            listOf(run("dawn", "2026-06-01T04:30:00Z", 5.0, offsetS = 3600), run("night", "2026-06-02T20:30:00Z", 5.0, offsetS = 3600)),
            utc, UnitSystem.METRIC,
        )
        assertEquals("dawn", t.of(TrophyKind.EARLY_BIRD).runId)
        assertEquals("night", t.of(TrophyKind.NIGHT_OWL).runId)
        assertFalse(t.of(TrophyKind.CHRISTMAS).earned)
        assertEquals(0f, t.of(TrophyKind.CHRISTMAS).share)
    }

    @Test
    fun daysInARowCountOnceADayAndStartAgainAfterAGap() {
        val runs = listOf("01", "02", "03", "05", "06", "07", "08", "09", "10").flatMap { d ->
            listOf(run("a$d", "2026-07-${d}T07:00:00Z", 5.0)) + if (d == "06") listOf(run("b$d", "2026-07-${d}T18:00:00Z", 3.0)) else emptyList()
        }
        val sixDays = TrophyMath.all(runs, utc, UnitSystem.METRIC).of(TrophyKind.DAYS_7)
        assertFalse(sixDays.earned)
        assertEquals(6.0, sixDays.best)
        val seven = TrophyMath.all(runs + run("a11", "2026-07-11T07:00:00Z", 5.0), utc, UnitSystem.METRIC).of(TrophyKind.DAYS_7)
        assertEquals(LocalDate(2026, 7, 11), seven.on)
        assertEquals("a11", seven.runId)
    }

    @Test
    fun weeksInARowAreMondayToSunday() {
        // One run each Sunday from 4 January: twelve weeks in a row, each Monday to Sunday.
        val sundays = (0 until 12).map { w -> LocalDate.fromEpochDays(LocalDate(2026, 1, 4).toEpochDays() + 7 * w) }
        val weekly = sundays.mapIndexed { i, d -> run("s$i", "${d}T07:00:00Z", 5.0) }
        val t = TrophyMath.all(weekly, utc, UnitSystem.METRIC).of(TrophyKind.WEEKS_12)
        assertEquals(sundays.last(), t.on)
        // A Sunday and the Monday after it are two weeks in a row.
        val twoWeeks = TrophyMath.all(listOf(run("sun", "2026-01-04T07:00:00Z", 5.0), run("mon", "2026-01-05T07:00:00Z", 5.0)), utc, UnitSystem.METRIC)
        assertEquals(2.0, twoWeeks.of(TrophyKind.WEEKS_12).best)
        val eleven = TrophyMath.all(weekly.dropLast(1), utc, UnitSystem.METRIC).of(TrophyKind.WEEKS_12)
        assertEquals(11.0, eleven.best)
    }

    @Test
    fun aMonthsDistanceIsInTheUnitsShownAndTheRunThatCrossedIt() {
        val runs = (1..9).map { d -> run("m$d", "2026-08-0${d}T07:00:00Z", 12.0) }
        val km = TrophyMath.all(runs, utc, UnitSystem.METRIC).of(TrophyKind.MONTH_100)
        // 12 km a day: past 100 km with the ninth.
        assertEquals("m9", km.runId)
        // 100 miles is further: not yet, 108 km of it so far.
        val miles = TrophyMath.all(runs, utc, UnitSystem.IMPERIAL).of(TrophyKind.MONTH_100)
        assertNull(miles.on)
        assertEquals(108_000.0, miles.best)
    }

    @Test
    fun onlyRunsCountAndTheHundredthRunMakesTheHundred() {
        val runs = (0 until 100).map { i -> run("r$i", "2026-01-01T00:00:00Z".replace("00:00:00", "${(i / 60).toString().padStart(2, '0')}:${(i % 60).toString().padStart(2, '0')}:00"), 1.0) }
        val walks = listOf(run("walk", "2025-12-01T07:00:00Z", 30.0, sport = Sport.WALKING))
        val t = TrophyMath.all(runs + walks, utc, UnitSystem.METRIC)
        assertEquals("r99", t.of(TrophyKind.RUNS_100).runId)
        assertFalse(t.of(TrophyKind.TEN_K).earned)
        // Its first minute is New Year's Day.
        assertEquals("r0", t.of(TrophyKind.NEW_YEAR).runId)
    }

    @Test
    fun underEachBadgeTheDayItWasEarnedOrTheBestSoFar() {
        val m = UnitSystem.METRIC
        assertEquals("12 Apr", TrophyWords.under(Trophy(TrophyKind.TEN_K, LocalDate(2026, 4, 12), "r"), m, 2026).english())
        assertEquals("12 Apr 2025", TrophyWords.under(Trophy(TrophyKind.TEN_K, LocalDate(2025, 4, 12), "r"), m, 2026).english())
        assertEquals("Best: 15.2 km", TrophyWords.under(Trophy(TrophyKind.HALF, best = 15_200.0, goal = 21_097.5), m, 2026).english())
        assertEquals("Best: 4 days", TrophyWords.under(Trophy(TrophyKind.DAYS_7, best = 4.0, goal = 7.0), m, 2026).english())
        assertEquals("37 runs", TrophyWords.under(Trophy(TrophyKind.RUNS_100, best = 37.0, goal = 100.0), m, 2026).english())
        assertEquals("Best: 1 h 32 min", TrophyWords.under(Trophy(TrophyKind.TWO_HOURS, best = 5520.0, goal = 7200.0), m, 2026).english())
        // Nothing to get closer to: what earns it.
        assertEquals("A run before 6:00", TrophyWords.under(Trophy(TrophyKind.EARLY_BIRD), m, 2026).english())
        assertEquals("100 mi in one month", TrophyWords.under(Trophy(TrophyKind.MONTH_100), UnitSystem.IMPERIAL, 2026).english())
    }

    @Test
    fun unseenAreTheEarnedOnesNotSeenNewestFirst() {
        val t = TrophyMath.all(
            listOf(run("ten", "2026-02-01T07:00:00Z", 10.0), run("half", "2026-05-01T07:00:00Z", 21.1, climbed = 520.0)),
            utc, UnitSystem.METRIC,
        )
        assertEquals(listOf(TrophyKind.HALF, TrophyKind.CLIMB, TrophyKind.TEN_K), TrophyMath.unseen(t, emptySet()).map { it.kind })
        assertEquals(listOf(TrophyKind.TEN_K), TrophyMath.unseen(t, setOf("HALF", "CLIMB")).map { it.kind })
        assertEquals(setOf(TrophyKind.HALF, TrophyKind.CLIMB), TrophyMath.earnedBy(t, "half").map { it.kind }.toSet())
    }
}
