package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.activities.Charts
import io.fitplatform.shared.film.Duel
import io.fitplatform.shared.film.Film
import io.fitplatform.shared.film.YearFilm
import io.fitplatform.shared.progress.YearMath
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class FilmTest {
    /** 1 km at 5:00, two minutes at a red light, 1 km at 4:00; a sample every ten seconds, 1% short of the run's own total. */
    private val steps = List(30) { 1000.0 / 30 } + List(12) { 0.0 } + List(24) { 1000.0 / 24 }
    private val meters = steps.runningFold(0.0) { sum, d -> sum + d * 0.99 }
    private val run = aRun("r", "2026-12-15T10:00:00Z").copy(distanceM = 2000.0, movingS = 540.0, elapsedS = 660.0)

    private fun film(change: (MutableMap<StreamMetric, List<Double?>>) -> Unit = {}): Film? {
        val series = mutableMapOf<StreamMetric, List<Double?>>(
            StreamMetric.TIME_OFFSET to meters.indices.map { it * 10.0 },
            StreamMetric.DISTANCE to meters,
            StreamMetric.LAT to meters.map { 41.0 + it / 111_000 },
            StreamMetric.LNG to meters.map { 20.0 },
            StreamMetric.HR to meters.indices.map { if (it <= 30) 140.0 else 160.0 },
        ).also(change)
        return Film.of(assertNotNull(Charts.build(ActivityStreams(meters.size, null, series), run.sport)), run)
    }

    @Test
    fun a_friends_part_of_the_way_is_raced_from_points_and_seconds_alone() {
        val way = List(101) { 41.0 + it * 20 / 111_195.0 to 20.0 }
        val duel = assertNotNull(Duel.of(Film.of(way, List(101) { it * 5 }), Film.of(way, List(101) { it * 6 })))
        assertEquals(600.0, duel.seconds, 0.01)
        assertEquals(-50.0, duel.gapAt(0.5), 0.5)
        assertNull(Film.of(way.take(1), listOf(0)))
    }

    @Test
    fun ends_on_the_runs_own_totals() {
        val film = assertNotNull(film())
        assertEquals(0.0, film.at(0f).meters!!, 0.01)
        assertEquals(2000.0, film.at(1f).meters!!, 0.01)
        assertEquals(540.0, film.at(1f).seconds, 0.01)
    }

    @Test
    fun two_runs_race_and_the_gap_is_where_each_was_at_the_same_place() {
        val mine = assertNotNull(film())
        // The same way at an even 4:45 a kilometre: 570 s.
        val even = List(57) { 2000.0 / 57 }.runningFold(0.0) { sum, d -> sum + d }
        val series = mapOf<StreamMetric, List<Double?>>(
            StreamMetric.TIME_OFFSET to even.indices.map { it * 10.0 }, StreamMetric.DISTANCE to even,
            StreamMetric.LAT to even.map { 41.0 + it / 111_000 }, StreamMetric.LNG to even.map { 20.0 },
        )
        val other = Film.of(assertNotNull(Charts.build(ActivityStreams(even.size, null, series), run.sport)), run.copy(movingS = 570.0))
        val duel = assertNotNull(Duel.of(mine, other))
        assertEquals(570.0, duel.seconds, 0.01)
        assertEquals(15.0, duel.gapAt(0.5), 0.5)
        assertEquals(-30.0, duel.gapAt(1.0), 0.01)
        assertEquals(listOf(15, -45), duel.splits(1000.0).map { it.seconds.roundToInt() })
        assertEquals(0.5, mine.shareAt(mine.secondsAt(0.5)!!)!!, 0.001)
        assertTrue(duel.behindShare(285.0) < 0.5)
        assertNull(Duel.of(mine, film { it -= StreamMetric.DISTANCE }))
    }

    @Test
    fun leaves_out_stops_and_tells_the_pace_of_the_moment() {
        val film = assertNotNull(film())
        val slow = film.at(0.3f)
        val fast = film.at(0.95f)
        assertEquals(1000 / 300.0, slow.speedMps!!, 0.05)
        assertEquals(1000 / 240.0, fast.speedMps!!, 0.05)
        assertEquals(140 to 160, slow.heart to fast.heart)
        // The red light takes no time: it is past the first kilometre right after it.
        assertTrue(film.at(0.57f).meters!! > 1020)
        val along = (0..100).map { film.at(it / 100f).meters!! }
        assertEquals(along.sorted(), along)
    }

    @Test
    fun shows_only_what_was_recorded() {
        val bare = assertNotNull(film { it -= StreamMetric.DISTANCE; it -= StreamMetric.HR }).at(0.5f)
        assertNull(bare.meters)
        assertNull(bare.speedMps)
        assertNull(bare.heart)
        assertNull(film { it -= StreamMetric.LAT }, "indoors there is no route to draw")
    }
}

class YearFilmTest {
    private val runs = listOf("2026-03-10", "2026-03-20", "2026-06-01", "2025-06-01").mapIndexed { i, day ->
        aRun("r$i", "${day}T10:00:00Z").copy(distanceM = 5000.0, polyline = if (i == 1) null else "_p~iF~ps|U_ulLnnqC_mqNvxq`@")
    }
    private val today = LocalDate(2026, 12, 22)

    private fun film(year: Int?, of: List<ActivitySummary> = runs) =
        YearFilm.of(of, assertNotNull(YearMath.running(of, year, TimeZone.UTC, today)), 2, TimeZone.UTC, today)

    @Test
    fun a_run_is_drawn_when_its_day_comes_and_the_end_is_the_years_total() {
        val film = assertNotNull(film(2026))
        assertEquals(LocalDate(2026, 3, 1), film.first)
        assertEquals(0, film.at(0f).runs)
        assertEquals(LocalDate(2026, 3, 1), film.at(0f).date)
        val middle = film.at(0.2f)
        assertEquals(2 to 10_000.0, middle.runs to middle.meters)
        val end = film.at(1f)
        assertEquals(3 to 15_000.0, end.runs to end.meters)
        assertEquals(today, end.date)
        assertEquals(listOf(true, false, true), film.runs.map { it.route != null }, "no map: it still counts")
    }

    @Test
    fun a_year_with_too_few_runs_or_no_map_has_no_film() {
        assertNull(film(2025))
        assertNull(film(null))
        assertNull(film(2026, runs.map { it.copy(polyline = null) }))
    }
}
