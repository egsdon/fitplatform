package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.RaceWords
import io.fitplatform.shared.activities.SameRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SameRouteTest {
    /** A loop of about 5 km: 1 km north, 1.5 km east, back south and west; [north] and [east] move it, in degrees. */
    private fun loop(north: Double = 0.0, east: Double = 0.0, backwards: Boolean = false): String {
        val corners = listOf(44.800 to 10.360, 44.809 to 10.360, 44.809 to 10.379, 44.800 to 10.379, 44.800 to 10.360)
            .map { (a, o) -> a + north to o + east }
        val points = corners.zipWithNext().flatMap { (p, q) -> List(10) { i -> p.first + (q.first - p.first) * i / 10 to p.second + (q.second - p.second) * i / 10 } } + corners.last()
        return encodePolyline(if (backwards) points.reversed() else points)
    }

    private fun run(id: String, day: Int, minutes: Double, km: Double = 5.0, line: String? = loop(), sport: Sport = Sport.RUNNING): ActivitySummary =
        aRun(id, "2026-11-${day.toString().padStart(2, '0')}T06:00:00Z", sport).copy(distanceM = km * 1000, movingS = minutes * 60, polyline = line)

    @Test
    fun onlyRunsThatWentTheSameWayCount() {
        val today = run("today", 20, 25.0)
        val others = listOf(
            run("shifted", 3, 24.0, km = 5.05, line = loop(north = 0.0003)), // 30 m off, GPS on another day: the same
            run("backwards", 4, 23.0, line = loop(backwards = true)),
            run("elsewhere", 5, 23.0, line = loop(east = 0.03)),
            run("longer", 6, 23.0, km = 6.0),
            run("treadmill", 7, 23.0, line = null),
            run("ride", 8, 10.0, sport = Sport.CYCLING),
        )
        val race = SameRoute.race(today, others + today)!!
        assertEquals(listOf("shifted", "today"), race.runs.map { it.id })
        assertEquals(1, race.place)
        assertEquals("shifted", race.last?.id)
        assertEquals(60.0, race.sinceLast)
        assertEquals(60.0, race.behindBest(today))
    }

    @Test
    fun fastestFirstAndTheLastOneBefore() {
        val today = run("today", 20, 24.5)
        val all = listOf(run("old-best", 1, 24.0), run("slow", 10, 26.0), today, run("later", 25, 25.0))
        val race = SameRoute.race(today, all)!!
        assertEquals(listOf("old-best", "today", "later", "slow"), race.runs.map { it.id })
        assertEquals(1, race.place)
        assertEquals("slow", race.last?.id, "the run before this one, not the one after")
        assertEquals(-90.0, race.sinceLast, "a minute and a half faster than last time")
    }

    @Test
    fun theHeadlineRacesLastTime() {
        fun headline(today: ActivitySummary, vararg others: ActivitySummary) = RaceWords.headline(SameRoute.race(today, others.toList() + today)!!).english()
        val today = run("today", 20, 24.5)
        assertEquals("1:30 faster than last time", headline(today, run("best", 1, 24.0), run("last", 10, 26.0)))
        assertEquals("41 s slower than last time", headline(today, run("best", 1, 24.0), run("last", 10, 24.5 - 41.0 / 60)))
        assertEquals("Same time as last time", headline(today, run("best", 1, 24.0), run("last", 10, 24.5)))
        assertEquals("Your best on this route", headline(today, run("last", 10, 26.0)))
        assertEquals("Your first time on this route", headline(today, run("later", 25, 24.0)))
    }

    @Test
    fun aloneOrWithoutGpsThereIsNothingToRace() {
        val today = run("today", 20, 25.0)
        assertNull(SameRoute.race(today, listOf(today)))
        assertNull(SameRoute.race(today, listOf(today, run("elsewhere", 5, 23.0, line = loop(north = 0.02)))))
        val treadmill = run("treadmill", 20, 25.0, line = null)
        assertNull(SameRoute.race(treadmill, listOf(treadmill, run("a", 1, 24.0))))
    }
}
