package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.progress.yearSky
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class YearSkyTest {
    private fun run(id: String, at: String, km: Double?, offsetS: Int? = 0, sport: Sport = Sport.RUNNING) = ActivitySummary(
        id = id, sport = sport, subSport = null, name = id, startAt = Instant.parse(at), utcOffsetS = offsetS,
        elapsedS = 1800.0, movingS = 1800.0, distanceM = km?.times(1000), avgSpeedMps = 3.0, avgHr = null, totalAscentM = null, trainingLoad = null, polyline = null,
    )

    private fun sky(vararg runs: ActivitySummary, year: Int = 2026) = yearSky(runs.toList(), year, TimeZone.UTC)

    @Test
    fun `across is the date where it was run and up is how far`() {
        val s = sky(
            run("first", "2026-01-01T06:00:00Z", 5.0), run("last", "2026-12-31T18:00:00Z", 20.0),
            // The last of June in UTC, the first of July where it was run.
            run("night", "2026-06-30T23:30:00Z", null, offsetS = 7200),
        ).stars.associateBy { it.id }
        assertEquals(0f, s.getValue("first").x, 0.001f)
        assertEquals(1f, s.getValue("last").x, 0.003f)
        assertEquals(0.75f, s.getValue("first").y, 0.001f)
        assertEquals(0f, s.getValue("last").y, 0.001f)
        assertEquals(1f, s.getValue("night").y, 0.001f)
        assertEquals(6, s.getValue("night").month)
    }

    @Test
    fun `a longer run is a larger star and one without a distance the smallest`() {
        val s = sky(run("a", "2026-03-01T07:00:00Z", 5.0), run("b", "2026-03-02T07:00:00Z", 21.1), run("c", "2026-03-03T07:00:00Z", null)).stars.associateBy { it.id }
        assertTrue(s.getValue("b").size > s.getValue("a").size)
        assertTrue(s.getValue("a").size > s.getValue("c").size)
        assertEquals(1f, s.getValue("b").size, 0.001f)
        assertEquals(0f, s.getValue("c").size, 0.001f)
    }

    @Test
    fun `only runs of that year are on it`() {
        val s = sky(run("old", "2025-06-01T07:00:00Z", 5.0), run("ride", "2026-06-01T07:00:00Z", 50.0, sport = Sport.CYCLING), run("run", "2026-06-01T07:00:00Z", 6.0))
        assertEquals(listOf("run"), s.stars.map { it.id })
    }

    @Test
    fun `the skyline is the distance of each month`() {
        val s = sky(run("a", "2026-01-05T07:00:00Z", 10.0), run("b", "2026-01-09T07:00:00Z", 10.0), run("c", "2026-03-02T07:00:00Z", 5.0))
        assertEquals(listOf(20_000.0, 0.0, 5_000.0) + List(9) { 0.0 }, s.months)
        assertEquals(listOf(1f, 0f, 0.25f), (0..2).map(s::high))
    }

    @Test
    fun `the longest run is named once there is something to be longer than`() {
        assertNull(sky(run("a", "2026-01-05T07:00:00Z", 10.0)).longest)
        assertEquals("b", sky(run("a", "2026-01-05T07:00:00Z", 10.0), run("b", "2026-01-09T07:00:00Z", 12.0)).longest?.id)
    }

    @Test
    fun `the longest run of each month makes the constellation`() {
        val s = sky(
            run("jan", "2026-01-05T07:00:00Z", 10.0), run("short", "2026-01-09T07:00:00Z", 4.0), run("dec", "2026-12-09T07:00:00Z", 6.0),
            run("unmeasured", "2026-02-09T07:00:00Z", null), run("mar", "2026-03-09T07:00:00Z", 7.0),
        )
        assertEquals(listOf("jan", "mar", "dec"), s.constellation.map { it.id })
        assertTrue(sky(run("a", "2026-01-05T07:00:00Z", 10.0), run("b", "2026-02-09T07:00:00Z", 12.0)).constellation.isEmpty(), "two stars are only a line")
    }

    @Test
    fun `a finger gets the nearest star and nothing far from all`() {
        val s = sky(run("a", "2026-01-05T07:00:00Z", 10.0), run("b", "2026-02-05T07:00:00Z", 10.0))
        val (a, b) = s.stars
        // On a sky 300 wide and 200 high.
        assertEquals("a", s.at(a.x * 300 + 4, a.y * 200 + 3, 300f, 200f, reach = 24f)?.id)
        assertEquals("b", s.at(b.x * 300 - 4, b.y * 200, 300f, 200f, reach = 24f)?.id)
        assertNull(s.at(280f, 190f, 300f, 200f, reach = 24f))
    }

    @Test
    fun `a finger on the skyline gets the month under it once it had a run`() {
        val s = sky(run("a", "2026-01-05T07:00:00Z", 10.0), run("b", "2026-12-05T07:00:00Z", 10.0))
        assertEquals(0, s.monthAt(3f, 240f))
        assertEquals(11, s.monthAt(240f, 240f))
        assertNull(s.monthAt(50f, 240f))
        assertEquals(11, s.lastMonth)
        // A step from January passes the empty months, and there is nothing after December.
        assertEquals(11, s.monthTowards(0, 1))
        assertEquals(0, s.monthTowards(11, 10))
        assertNull(s.monthTowards(11, 12))
    }

    @Test
    fun `a year without a run is an empty sky`() {
        val s = sky()
        assertTrue(s.stars.isEmpty())
        assertTrue(s.months.all { it == 0.0 })
        assertEquals(0f, s.high(0))
        assertNull(s.lastMonth)
        assertNull(s.longest)
    }
}
