package io.fitplatform.backend.activity

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.fit.FitWriter
import io.fitplatform.contracts.fit.Track
import io.fitplatform.contracts.fit.TrackPoint
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** A file anyone could have made is in the log like a run typed in, and earns nothing in the games. */
class MadeUpRunTest : IntegrationTest() {
    /** Its own second for each test: the runs of all of them are in one database. */
    private val start = Instant.fromEpochSeconds((Clock.System.now() - 20.days).epochSeconds - Random.nextLong(5_000_000))

    /** 3 m/s north, a point every [each] seconds. */
    private fun run(startAt: Instant = start, seconds: Int = 1200, each: Int = 1, indoor: Boolean = false): Track {
        val points = (0..seconds step each).map { TrackPoint(it * 1000L, if (indoor) null else 44.8 + it * 3.0 / 111_320, if (indoor) null else 10.33, if (indoor) 0.0 else it * 3.0) }
        return Track(Sport.RUNNING, startAt, 3600, seconds * 1000L, seconds * 1000L, points, indoor = indoor, distanceM = seconds * 3.0)
    }

    private fun sourceOf(track: Track, token: String = register().accessToken): ActivitySource =
        perform(get(ApiPaths.activity(importFit(token, FitWriter.write(track))), token)).decode<ActivityDetailDto>().summary.source

    @Test
    fun `someone else's run counts for them, and two who ran together both count`() {
        assertEquals(ActivitySource.FIT_UPLOAD, sourceOf(run()))
        assertEquals(ActivitySource.MANUAL, sourceOf(run()), "a friend's file")
        assertEquals(ActivitySource.MANUAL, sourceOf(run(each = 2)), "nor written anew")
        assertEquals(ActivitySource.FIT_UPLOAD, sourceOf(run(seconds = 1230)), "started together, stopped apart")
    }

    @Test
    fun `a run that hasn't been yet doesn't count`() {
        assertEquals(ActivitySource.MANUAL, sourceOf(run(Clock.System.now() + 3.hours)))
        assertEquals(ActivitySource.FIT_UPLOAD, sourceOf(run(Clock.System.now() - 3.hours)))
    }

    @Test
    fun `a distance without the way there doesn't count, but on a treadmill there is none`() {
        assertEquals(ActivitySource.MANUAL, sourceOf(run(each = 600)), "three points in twenty minutes")
        assertEquals(ActivitySource.FIT_UPLOAD, sourceOf(run(start + 2.hours, each = 20)), "a watch that saves space")
        assertEquals(ActivitySource.FIT_UPLOAD, sourceOf(run(start + 4.hours, indoor = true)))
    }
}
