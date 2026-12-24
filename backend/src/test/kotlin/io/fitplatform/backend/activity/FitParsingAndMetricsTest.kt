package io.fitplatform.backend.activity

import io.fitplatform.backend.activity.fit.FitActivityParser
import io.fitplatform.backend.activity.fit.FitFileException
import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import org.junit.jupiter.api.Test
import java.time.ZoneId
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Parser and calculations, without Spring or a database. */
class FitParsingAndMetricsTest {

    private val run = FitActivityParser.parse(FitFixtures.activity())

    @Test
    fun `parses the summary, laps, device and local offset as recorded`() {
        assertEquals(Sport.RUNNING, run.sport)
        assertNull(run.subSport) // GENERIC adds nothing
        assertEquals(Instant.parse("2026-12-01T06:30:00Z"), run.startAt)
        assertEquals(3600, run.utcOffsetS)
        assertEquals(1621.0, run.elapsedS)
        assertEquals(1560.0, run.timerS)
        assertEquals(5200.0, run.distanceM!!, 0.01)
        assertEquals(151, run.avgHr)
        assertEquals(160, run.maxHr)
        assertEquals(CadenceUnit.STEPS_PER_MIN, run.cadenceUnit)
        assertEquals(171.0, run.avgCadence!!, 0.01) // 2 × (85 + 0.5)
        assertEquals(85.0, run.deviceTrainingLoad)
        assertEquals(400, run.calories)
        assertEquals(listOf("MANUAL", "SESSION_END"), run.laps.map { it.trigger })
        assertEquals(2500.0, run.laps[0].distanceM!!, 0.01)
        val device = assertNotNull(run.device)
        assertEquals("FR965", device.product?.uppercase())
        assertEquals("GARMIN", device.manufacturer.uppercase())
        assertEquals("19.21", device.softwareVersion)
    }

    @Test
    fun `samples keep gaps, convert positions to degrees and cadence to steps per minute`() {
        val s = run.samples
        assertEquals(751 + 811, s.size)
        assertEquals(0.0, s.time.first())
        assertEquals(1621.0, s.time.last())
        assertEquals(811.0, s.time[751]) // first sample after the pause
        assertEquals(44.8, s[StreamMetric.LAT]!![0], 1e-6)
        assertEquals(10.33, s[StreamMetric.LNG]!![0], 1e-6)
        assertEquals(171.0, s[StreamMetric.CADENCE]!![10], 0.01)
        assertEquals(140.0, s[StreamMetric.HR]!![10])
        assertNull(s[StreamMetric.POWER]) // never recorded: no column at all
    }

    @Test
    fun `a sport without distance has no distance, speed or moving time instead of zeros`() {
        val strength = FitActivityParser.parse(FitFixtures.strengthSession())
        assertEquals(Sport.STRENGTH, strength.sport)
        assertEquals(2400.0, strength.elapsedS)
        assertEquals(119, strength.avgHr)
        assertNull(strength.distanceM)
        assertNull(strength.avgSpeedMps)
        assertNull(strength.maxSpeedMps)
        assertNull(strength.laps.single().distanceM)
        val s = strength.samples
        assertNull(s[StreamMetric.DISTANCE])
        assertNull(s[StreamMetric.SPEED])
        assertEquals(241, assertNotNull(s[StreamMetric.HR]).size)
        assertNull(ActivityMetrics.movingTimeline(s.time, s[StreamMetric.DISTANCE], s[StreamMetric.SPEED]))
    }

    @Test
    fun `rejects files that are not activities, damaged, or not FIT`() {
        assertContains(assertFailsWith<FitFileException> { FitActivityParser.parse(FitFixtures.workoutFile()) }.message!!, "not an activity")
        val damaged = FitFixtures.activity().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        assertContains(assertFailsWith<FitFileException> { FitActivityParser.parse(damaged) }.message!!, "damaged")
        assertFailsWith<FitFileException> { FitActivityParser.parse("hello, not a fit file".toByteArray()) }
    }

    @Test
    fun `a small file made of more samples than any activity has is refused before it fills the memory`() {
        val problem = assertFailsWith<FitFileException> { FitActivityParser.parse(FitFixtures.samplesOnly(FitActivityParser.MOST_SAMPLES + 1)) }
        assertContains(problem.message!!, "longer than an activity")
    }

    @Test
    fun `samples written out of order are put in order`() {
        val s = FitActivityParser.parse(FitFixtures.activity(FitFixtures.Spec(backwards = true))).samples
        assertEquals(run.samples.time.toList(), s.time.toList())
        assertEquals(run.samples[StreamMetric.LAT]!!.toList(), s[StreamMetric.LAT]!!.toList())
        assertEquals(run.samples[StreamMetric.CADENCE]!!.toList(), s[StreamMetric.CADENCE]!!.toList())
    }

    @Test
    fun `an interval session parses into laps, splits and efforts that match its plan`() {
        val bytes = FitFixtures.intervalRun()
        // Set FIT_DEMO_OUT to a file path to get this run for importing into the app by hand.
        System.getenv("FIT_DEMO_OUT")?.let { java.io.File(it).writeBytes(bytes) }
        val a = FitActivityParser.parse(bytes)
        assertEquals(7300.0, a.distanceM!!, 0.01)
        assertEquals(2340.0, a.elapsedS)
        assertEquals(10, a.laps.size)
        assertEquals(listOf(1500.0, 800.0, 400.0), a.laps.take(3).map { it.distanceM!! }.map { Math.round(it).toDouble() })
        assertEquals("SESSION_END", a.laps.last().trigger)

        val s = a.samples
        assertEquals(2341, s.size)
        val moving = ActivityMetrics.movingTimeline(s.time, s[StreamMetric.DISTANCE], s[StreamMetric.SPEED])
        val splits = ActivityMetrics.splits(s.time, moving, s[StreamMetric.DISTANCE], s[StreamMetric.ALTITUDE], s[StreamMetric.HR], 1000.0)
        assertEquals(8, splits.size) // 7 full km + 300 m
        assertEquals(1000 / 3.0, splits[0].movingS, 0.2)
        assertEquals(300.0, splits[7].distanceM, 0.1)
        // Fastest km: the last 200 m of the warm-up (3.0 m/s) into the first 800 m rep (4.0 m/s).
        val km = ActivityMetrics.bestEfforts(s.time, s[StreamMetric.DISTANCE]).single { it.type == EffortType.KM_1 }
        assertEquals(200 / 3.0 + 200, km.elapsedS, 0.5)
        // Heart rate rises in every rep and falls in every jog.
        val hr = s[StreamMetric.HR]!!
        assertTrue(hr[699] > hr[500] && hr[859] < hr[699], "HR ${hr[500]} → ${hr[699]} → ${hr[859]}")
    }

    @Test
    fun `moving time leaves out the pause`() {
        val s = run.samples
        val moving = assertNotNull(ActivityMetrics.movingTimeline(s.time, s[StreamMetric.DISTANCE], s[StreamMetric.SPEED]))
        assertEquals(1560.0, moving.last(), 0.01)
        // Standing still with the timer running is not moving either.
        val time = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0)
        val distance = doubleArrayOf(0.0, 3.0, 3.1, 3.2, 6.0)
        assertEquals(2.0, ActivityMetrics.movingTimeline(time, distance, null)!!.last())
        assertNull(ActivityMetrics.movingTimeline(time, null, null))
    }

    @Test
    fun `km splits interpolate boundaries and show where the pause was`() {
        val s = run.samples
        val moving = ActivityMetrics.movingTimeline(s.time, s[StreamMetric.DISTANCE], s[StreamMetric.SPEED])
        val splits = ActivityMetrics.splits(s.time, moving, s[StreamMetric.DISTANCE], s[StreamMetric.ALTITUDE], s[StreamMetric.HR], 1000.0)
        assertEquals(6, splits.size)
        splits.take(5).forEach { assertEquals(1000.0, it.distanceM, 0.1); assertEquals(300.0, it.movingS, 0.2) }
        assertEquals(361.0, splits[2].elapsedS, 0.2) // the 61 s pause is in km 3
        assertEquals(300.0, splits[1].elapsedS, 0.2)
        assertEquals(200.0, splits[5].distanceM, 0.1)
        assertEquals(60.0, splits[5].movingS, 0.2)
        assertEquals(10.0 / 3, splits[0].avgSpeedMps!!, 0.002)
        assertEquals(10.0, splits[0].elevationDiffM!!, 0.3)
        assertEquals(140, splits[0].avgHr)
        assertEquals(160, splits[4].avgHr)

        val miles = ActivityMetrics.splits(s.time, moving, s[StreamMetric.DISTANCE], null, null, 1609.344)
        assertEquals(4, miles.size) // 3 full miles + 371.97 m
        assertEquals(482.8, miles[0].movingS, 0.2)
    }

    @Test
    fun `best efforts use elapsed time, so the 5K includes the pause`() {
        val s = run.samples
        val efforts = ActivityMetrics.bestEfforts(s.time, s[StreamMetric.DISTANCE]).associateBy { it.type }
        assertEquals(setOf(EffortType.KM_1, EffortType.MILE_1, EffortType.KM_5), efforts.keys)
        assertEquals(300.0, efforts.getValue(EffortType.KM_1).elapsedS, 0.2)
        assertEquals(482.8, efforts.getValue(EffortType.MILE_1).elapsedS, 0.2)
        assertEquals(1561.0, efforts.getValue(EffortType.KM_5).elapsedS, 0.2)
    }

    @Test
    fun `best efforts ignore GPS jumps faster than any runner`() {
        val time = DoubleArray(1000) { it.toDouble() }
        val distance = DoubleArray(1000) { it * 3.0 }.also { for (i in 100 until 1000) it[i] += 1000.0 } // 1 km jump in 1 s
        val km = ActivityMetrics.bestEfforts(time, distance).single { it.type == EffortType.KM_1 }
        assertTrue(km.elapsedS >= 100.0, "a 1 km effort of ${km.elapsedS} s is impossible")
    }

    @Test
    fun `Edwards training load weights minutes by heart-rate zone and needs max HR`() {
        val s = run.samples
        // 750 s at 140/190 = 74 % (zone 3) + 810 s at 160/190 = 84 % (zone 4) = 12.5 × 3 + 13.5 × 4
        assertEquals(91.5, ActivityMetrics.edwardsTrimp(s.time, s[StreamMetric.HR], 190))
        assertNull(ActivityMetrics.edwardsTrimp(s.time, s[StreamMetric.HR], null))
        assertNull(ActivityMetrics.edwardsTrimp(s.time, null, 190))
    }

    @Test
    fun `polyline uses the standard encoding and simplifies a straight line to its ends`() {
        // Example from Google's polyline algorithm documentation.
        assertEquals(
            "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
            ActivityMetrics.encodePolyline(listOf(38.5 to -120.2, 40.7 to -120.95, 43.252 to -126.453)),
        )
        val s = run.samples
        val encoded = assertNotNull(ActivityMetrics.simplifiedPolyline(s[StreamMetric.LAT], s[StreamMetric.LNG]))
        assertEquals(2, decodePolyline(encoded).size)
        assertNull(ActivityMetrics.simplifiedPolyline(null, null))
    }

    @Test
    fun `polyline of a winding route stays within the point budget`() {
        val n = 20_000
        val lat = DoubleArray(n) { 44.8 + it * 1e-5 }
        val lng = DoubleArray(n) { 10.33 + 0.01 * kotlin.math.sin(it / 50.0) }
        val points = decodePolyline(ActivityMetrics.simplifiedPolyline(lat, lng, maxPoints = 200)!!)
        assertTrue(points.size in 20..200, "got ${points.size} points")
        assertEquals(44.8, points.first().first, 1e-5)
    }

    @Test
    fun `stream codec round-trips values and gaps at each metric's resolution`() {
        val values = doubleArrayOf(44.81234567, Double.NaN, -0.0000001, 44.8, Double.NaN, Double.NaN, -179.9999999)
        val scale = StreamCodec.scaleFor(StreamMetric.LAT)
        val decoded = StreamCodec.decode(StreamCodec.encode(values, scale), scale, values.size)
        values.indices.forEach { i ->
            if (values[i].isNaN()) assertTrue(decoded[i].isNaN()) else assertEquals(values[i], decoded[i], 1e-7)
        }
        val time = run.samples.time
        val packed = StreamCodec.encode(time, 1000.0)
        assertTrue(packed.size < time.size / 4, "1 Hz time offsets should pack to well under a byte per sample")
    }

    @Test
    fun `downsampling keeps every series aligned and positions on the recorded path`() {
        val s = run.samples
        val columns = linkedMapOf(StreamMetric.TIME_OFFSET to s.time) + s.columns
        val reduced = ActivityMetrics.downsample(columns, 100)
        reduced.values.forEach { assertEquals(100, it.size) }
        val lats = reduced.getValue(StreamMetric.LAT).filterNotNull()
        assertTrue(lats.all { lat -> s[StreamMetric.LAT]!!.any { kotlin.math.abs(it - lat) < 1e-12 } })
        assertEquals(140.0, reduced.getValue(StreamMetric.HR).first())
        assertEquals(160.0, reduced.getValue(StreamMetric.HR).last())
        // Short series are returned as they are.
        assertEquals(s.size, ActivityMetrics.downsample(columns, 5000).getValue(StreamMetric.HR).size)
    }

    @Test
    fun `default names follow the local time of day`() {
        val start = Instant.parse("2026-12-01T06:30:00Z")
        assertEquals("Morning Run", ActivityImportService.defaultName(Sport.RUNNING, null, start, 3600, ZoneId.of("UTC")))
        assertEquals("Night Trail Run", ActivityImportService.defaultName(Sport.RUNNING, "TRAIL", start, -8 * 3600, ZoneId.of("UTC")))
        // No offset in the file: the profile's time zone decides.
        assertEquals("Lunch Ride", ActivityImportService.defaultName(Sport.CYCLING, null, start, null, ZoneId.of("Asia/Karachi")))
    }
}

/** Test-only decoder for the Google polyline format. */
fun decodePolyline(encoded: String): List<Pair<Double, Double>> {
    val points = mutableListOf<Pair<Double, Double>>()
    var index = 0
    var lat = 0L
    var lng = 0L
    fun next(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            val b = encoded[index++].code - 63
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
    }
    while (index < encoded.length) {
        lat += next()
        lng += next()
        points += lat / 1e5 to lng / 1e5
    }
    return points
}
