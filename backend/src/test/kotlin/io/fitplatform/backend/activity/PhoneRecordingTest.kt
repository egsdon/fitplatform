package io.fitplatform.backend.activity

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.fit.FitActivityParser
import io.fitplatform.backend.decode
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.activity.displayName
import io.fitplatform.contracts.fit.FitWriter
import io.fitplatform.contracts.fit.Track
import io.fitplatform.contracts.fit.TrackLap
import io.fitplatform.contracts.fit.TrackPoint
import kotlin.time.toJavaInstant
import io.fitplatform.backend.get
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** What the phone writes, read by Garmin's own decoder, and what becomes of it. */
class PhoneRecordingTest : IntegrationTest() {
    private val start = Instant.parse("2026-12-01T06:30:00Z")

    /** 3 m/s north, a point a second, with a pause of 40 s after ten minutes. */
    private fun track(startAt: Instant = start, seconds: Int = 1500, sport: Sport = Sport.RUNNING): Track {
        val points = (0..seconds).map { s ->
            val m = s * 3.0
            TrackPoint((if (s <= 600) s else s + 40) * 1000L + 300, 44.8 + m / 111_320, 10.33, m)
        }
        return Track(sport, startAt, 3600, points.last().elapsedMs, seconds * 1000L, points)
    }

    @Test
    fun `Garmin's decoder reads everything the phone measured`() {
        val p = FitActivityParser.parse(FitWriter.write(track()))
        assertEquals(Sport.RUNNING, p.sport)
        assertEquals(start, p.startAt)
        assertEquals(3600, p.utcOffsetS)
        assertEquals(1500.0, p.timerS)
        assertEquals(1540.3, p.elapsedS!!, 0.01)
        assertEquals(4500.0, p.distanceM!!, 0.01)
        assertEquals(3.0, p.avgSpeedMps!!, 0.01)
        assertEquals(3.0, p.maxSpeedMps!!, 0.01)
        assertEquals("Phone", p.device!!.let { DeviceDto(it.manufacturer, it.product).displayName() })
        assertEquals(1501, p.samples.size)
        assertEquals(44.8, p.samples[StreamMetric.LAT]!!.first(), 1e-6)
        assertEquals(10.33, p.samples[StreamMetric.LNG]!!.last(), 1e-6)
        assertEquals(4500.0, p.samples[StreamMetric.DISTANCE]!!.last(), 0.01)
        assertTrue(p.avgHr == null && p.calories == null && p.totalAscentM == null, "nothing it didn't measure")
        assertEquals(Sport.WALKING, FitActivityParser.parse(FitWriter.write(track(sport = Sport.WALKING))).sport)
        assertEquals(Sport.CYCLING, FitActivityParser.parse(FitWriter.write(track(sport = Sport.CYCLING))).sport)
    }

    @Test
    fun `a recorded run is a run like any other`() {
        val token = register().accessToken
        val detail = perform(get(ApiPaths.activity(importFit(token, FitWriter.write(track()))), token)).decode<ActivityDetailDto>()
        assertEquals("Morning Run", detail.summary.name)
        assertEquals(5, detail.splitsKm.size)
        assertEquals(1500.0, detail.summary.movingS!!, 2.0)
        assertNotNull(detail.summary.polyline)
        assertTrue(detail.bestEfforts.isNotEmpty())
    }

    @Test
    fun `a treadmill run has the time and pulse the phone measured, the distance read off it, and no place`() {
        val points = (1..1800).map { TrackPoint(it * 1000L, null, null, 0.0, if (it <= 900) 130 else 150) }
        val track = Track(Sport.RUNNING, start, 3600, 1_860_000, 1_800_000, points, listOf(TrackLap(0, 900_000, 900_000, 0.0, 0)), indoor = true, distanceM = 5200.0)
        val p = FitActivityParser.parse(FitWriter.write(track))
        assertEquals("TREADMILL", p.subSport)
        assertEquals(5200.0, p.distanceM)
        assertEquals(2.889, p.avgSpeedMps!!, 0.001)
        assertEquals(null, p.maxSpeedMps, "nobody measured the fastest")
        assertEquals(140, p.avgHr)
        assertEquals(1800, p.samples.size)
        assertEquals(setOf(StreamMetric.HR), p.samples.columns.keys, "nothing it didn't measure")
        assertEquals(null, p.laps.single().distanceM)
        assertEquals(130, p.laps.single().avgHr)

        val token = register().accessToken
        val detail = perform(get(ApiPaths.activity(importFit(token, FitWriter.write(track))), token)).decode<ActivityDetailDto>()
        assertEquals("Morning Treadmill Run", detail.summary.name)
        assertEquals(1800.0, detail.summary.movingS, "without the pause")
        assertTrue(detail.summary.polyline == null && detail.splitsKm.isEmpty() && detail.bestEfforts.isEmpty())

        val bare = FitWriter.write(track.copy(startAt = start + 60.minutes, points = emptyList(), laps = emptyList(), distanceM = 0.0))
        val told = perform(get(ApiPaths.activity(importFit(token, bare)), token)).decode<ActivityDetailDto>().summary
        assertEquals(null, told.distanceM, "nobody said how far")
        assertEquals(1800.0, told.movingS)
        assertEquals("INDOOR_WALKING", FitActivityParser.parse(FitWriter.write(track.copy(sport = Sport.WALKING))).subSport)
    }

    @Test
    fun `the watch's own recording takes the place of the phone's, whichever comes first`() {
        val watch = FitFixtures.activity(FitFixtures.Spec(start = start.toJavaInstant()))
        val phone = FitWriter.write(track(start - 3.minutes))

        val a = register().accessToken
        val byPhone = importFit(a, phone)
        val byWatch = importFit(a, watch)
        assertNotEquals(byPhone, byWatch)
        perform(get(ApiPaths.activity(byPhone), a)).problem(404)
        assertEquals(byWatch, importFit(a, phone), "the phone's again is the same run")

        // Started together, too.
        val b = register().accessToken
        val nextDay = start + 1.days
        val first = importFit(b, FitWriter.write(track(nextDay)))
        assertNotEquals(first, importFit(b, FitFixtures.activity(FitFixtures.Spec(start = nextDay.toJavaInstant()))))

        // Another run later that day is another run.
        assertNotEquals(byWatch, importFit(a, FitWriter.write(track(start + 60.minutes))))
    }
}
