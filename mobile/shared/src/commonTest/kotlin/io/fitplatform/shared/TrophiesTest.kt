package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.streets.StreetRunDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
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
        assertEquals("A run before 06:00", TrophyWords.under(Trophy(TrophyKind.EARLY_BIRD), m, 2026).english())
        assertEquals("100 mi in one month", TrophyWords.under(Trophy(TrophyKind.MONTH_100), UnitSystem.IMPERIAL, 2026).english())
    }

    @Test
    fun unseenAreTheEarnedOnesNotSeenNewestFirst() {
        val t = TrophyMath.all(
            listOf(run("ten", "2026-02-01T07:00:00Z", 10.0), run("half", "2026-05-01T07:00:00Z", 21.1, climbed = 520.0)),
            utc, UnitSystem.METRIC,
        )
        assertEquals(listOf(TrophyKind.HALF, TrophyKind.CLIMB, TrophyKind.COMEBACK, TrophyKind.FIVE_K, TrophyKind.TEN_K), TrophyMath.unseen(t, emptySet()).map { it.kind })
        assertEquals(listOf(TrophyKind.TEN_K), TrophyMath.unseen(t, setOf("HALF", "CLIMB", "COMEBACK", "FIVE_K")).map { it.kind })
        assertEquals(listOf(TrophyKind.HALF, TrophyKind.CLIMB, TrophyKind.COMEBACK), TrophyMath.earnedBy(t, "half").map { it.kind }, "the longest distance first")
    }

    @Test
    fun streets_earn_theirs_with_the_run_that_made_it() {
        fun street(id: String, day: String, newM: Int, ranM: Int, streets: Int) = StreetRunDto(id, kotlin.time.Instant.parse("${day}T07:00:00Z"), newM, 0, ranM, streets)
        val town = TownStreetsDto(
            StreetsStatus.READY, "Town", totalM = 100_000, ranM = 30_000, streets = 300, streetsRan = 40,
            runs = listOf(street("c", "2026-07-03", 21_000, 30_000, 40), street("b", "2026-07-02", 5_200, 9_200, 12), street("a", "2026-07-01", 4_000, 4_000, 6)),
        )
        val t = TrophyMath.all(emptyList(), utc, UnitSystem.METRIC, town)
        assertEquals("b" to LocalDate(2026, 7, 2), t.of(TrophyKind.NEW_5K).let { it.runId to it.on })
        assertEquals("c", t.of(TrophyKind.TOWN_10).runId)
        assertEquals("30%", TrophyWords.under(t.of(TrophyKind.TOWN_50), UnitSystem.METRIC, 2026).english())
        assertEquals("40 of 50", TrophyWords.under(t.of(TrophyKind.STREETS_50), UnitSystem.METRIC, 2026).english())
        assertFalse(TrophyMath.all(emptyList(), utc, UnitSystem.METRIC).of(TrophyKind.TOWN_10).earned)
    }

    private fun all(vararg runs: ActivitySummary, units: UnitSystem = UnitSystem.METRIC) = TrophyMath.all(runs.toList(), utc, units)

    @Test
    fun aWeekendIsItsSaturdayAndItsSunday() {
        // 7 March 2026 is a Saturday.
        val t = all(run("sat", "2026-03-07T07:00:00Z", 5.0), run("sun", "2026-03-08T07:00:00Z", 5.0), run("sun2", "2026-03-08T17:00:00Z", 5.0))
        assertEquals("sun", t.of(TrophyKind.WEEKEND).runId)
        assertEquals("sun2", t.of(TrophyKind.DOUBLE).runId)
        val not = all(run("sun", "2026-03-08T07:00:00Z", 5.0), run("mon", "2026-03-09T07:00:00Z", 5.0), run("sat", "2026-03-14T07:00:00Z", 5.0))
        assertFalse(not.of(TrophyKind.WEEKEND).earned)
        assertFalse(not.of(TrophyKind.DOUBLE).earned)
    }

    @Test
    fun aComebackIsAfterThirtyDaysOff() {
        assertFalse(all(run("a", "2026-03-01T07:00:00Z", 5.0), run("b", "2026-03-30T07:00:00Z", 5.0)).of(TrophyKind.COMEBACK).earned)
        assertEquals("b", all(run("a", "2026-03-01T07:00:00Z", 5.0), run("b", "2026-03-31T07:00:00Z", 5.0)).of(TrophyKind.COMEBACK).runId)
    }

    @Test
    fun theDaysOfTheYear() {
        val t = all(
            run("love", "2026-02-14T07:00:00Z", 5.0), run("friday", "2026-03-13T07:00:00Z", 5.0), run("noon", "2026-06-21T12:30:00Z", 5.0), run("pumpkin", "2026-10-31T07:00:00Z", 5.0),
        )
        assertEquals("love", t.of(TrophyKind.VALENTINE).runId)
        assertEquals("friday", t.of(TrophyKind.FRIDAY_13).runId)
        assertEquals("noon", t.of(TrophyKind.LONGEST_DAY).runId)
        assertEquals("noon", t.of(TrophyKind.LUNCH).runId)
        assertEquals("pumpkin", t.of(TrophyKind.HALLOWEEN).runId)
    }

    @Test
    fun totalsAddUpOverAllRuns() {
        val t = all(*Array(9) { i -> run("r$i", "2026-04-0${i + 1}T07:00:00Z", 10.0, climbed = 1000.0) })
        assertEquals("r8", t.of(TrophyKind.EVEREST).runId, "9000 m is past Everest")
        assertEquals(9.0, t.of(TrophyKind.RUNS_10).best)
        assertEquals(90_000.0, t.of(TrophyKind.TOTAL_5000).best)
        assertEquals("90 km", TrophyWords.under(t.of(TrophyKind.TOTAL_5000), UnitSystem.METRIC, 2026).english())
        assertEquals("9 runs", TrophyWords.under(t.of(TrophyKind.RUNS_10), UnitSystem.METRIC, 2026).english())
    }

    @Test
    fun everyMonthIsOfOneYear() {
        val months = (1..12).map { m -> run("m$m", "2026-${m.toString().padStart(2, '0')}-10T07:00:00Z", 5.0) }
        assertEquals("m12", all(*months.toTypedArray()).of(TrophyKind.MONTHS_12).runId)
        val split = months.drop(1) + run("next", "2027-01-10T07:00:00Z", 5.0)
        val t = all(*split.toTypedArray()).of(TrophyKind.MONTHS_12)
        assertFalse(t.earned)
        assertEquals(11.0, t.best)
    }

    @Test
    fun placesAreOtherTownsNotOtherStreets() {
        // Encoded starts: 42.7,21.2 then each further north; 0.1 degrees is another street's worth.
        fun at(id: String, day: Int, lat: Double) = run(id, "2026-05-0${day}T07:00:00Z", 5.0).copy(polyline = encode(lat) + encode(21.2))
        val near = all(at("a", 1, 42.7), at("b", 2, 42.8), at("c", 3, 43.2)).of(TrophyKind.PLACES_5)
        assertEquals(2.0, near.best)
        val five = all(at("a", 1, 42.7), at("b", 2, 43.2), at("c", 3, 43.7), at("d", 4, 44.2), at("e", 5, 44.7)).of(TrophyKind.PLACES_5)
        assertEquals("e", five.runId)
    }

    /** One number of a route's line, as map services write it. */
    private fun encode(v: Double): String {
        var n = (v * 1e5).toInt() shl 1
        val out = StringBuilder()
        while (n >= 0x20) {
            out.append(((0x20 or (n and 0x1f)) + 63).toChar())
            n = n shr 5
        }
        return out.append((n + 63).toChar()).toString()
    }
}
