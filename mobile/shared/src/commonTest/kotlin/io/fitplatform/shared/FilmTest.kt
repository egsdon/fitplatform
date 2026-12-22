package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.domain.ActivityStreams
import io.fitplatform.shared.activities.Charts
import io.fitplatform.shared.film.Film
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun ends_on_the_runs_own_totals() {
        val film = assertNotNull(film())
        assertEquals(0.0, film.at(0f).meters!!, 0.01)
        assertEquals(2000.0, film.at(1f).meters!!, 0.01)
        assertEquals(540.0, film.at(1f).seconds, 0.01)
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
