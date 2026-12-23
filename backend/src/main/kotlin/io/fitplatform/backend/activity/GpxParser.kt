package io.fitplatform.backend.activity

import io.fitplatform.backend.activity.fit.FitFileException
import io.fitplatform.backend.activity.fit.ParsedActivity
import io.fitplatform.backend.activity.fit.Samples
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import java.io.ByteArrayInputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamException
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.DurationUnit
import kotlin.time.Instant

/** Reads a track with its times, as Strava, Garmin and most apps write one. */
object GpxParser {
    fun looksLikeGpx(bytes: ByteArray): Boolean = "<gpx" in String(bytes, 0, minOf(bytes.size, HEAD), Charsets.UTF_8)

    private class Point(val lat: Double, val lng: Double) {
        var at: Instant? = null
        var altitude = Double.NaN
        var heart = Double.NaN
        var cadence = Double.NaN
    }

    fun parse(bytes: ByteArray): ParsedActivity {
        val (type, all) = try {
            read(bytes)
        } catch (_: XMLStreamException) {
            throw FitFileException("The GPX file could not be read.")
        }
        val timed = all.filter { it.at != null }
        // In the order of their times: some apps write a stretch twice.
        val points = timed.fold(ArrayList<Point>(timed.size)) { kept, p -> kept.also { if (it.isEmpty() || p.at!! > it.last().at!!) it += p } }
        if (points.size < 2) throw FitFileException("This GPX file has no times, so it isn't an activity.")
        val start = points.first().at!!
        val time = DoubleArray(points.size) { (points[it].at!! - start).toDouble(DurationUnit.SECONDS) }
        if (time.last() > MOST_S) throw FitFileException("This GPX file is longer than an activity.")
        val distance = DoubleArray(points.size)
        for (i in 1 until points.size) distance[i] = distance[i - 1] + meters(points[i - 1], points[i])
        val moving = ActivityMetrics.movingTimeline(time, distance, null)?.last()?.takeIf { it > 0 }
        val columns = buildMap {
            put(StreamMetric.LAT, DoubleArray(points.size) { points[it].lat })
            put(StreamMetric.LNG, DoubleArray(points.size) { points[it].lng })
            put(StreamMetric.DISTANCE, distance)
            fun measured(metric: StreamMetric, value: (Point) -> Double) = DoubleArray(points.size) { value(points[it]) }.takeIf { v -> v.any { it.isFinite() } }?.let { put(metric, it) }
            measured(StreamMetric.ALTITUDE) { it.altitude }
            measured(StreamMetric.HR) { it.heart }
            measured(StreamMetric.CADENCE) { it.cadence }
        }
        val heart = columns[StreamMetric.HR]?.filter { it.isFinite() }
        return ParsedActivity(
            sport = type, subSport = null, fitSport = null, startAt = start, utcOffsetS = null, elapsedS = time.last(), timerS = time.last(), distanceM = distance.last(),
            avgSpeedMps = moving?.let { distance.last() / it }, maxSpeedMps = null, avgHr = heart?.average()?.roundToInt(), maxHr = heart?.max()?.roundToInt(),
            avgCadence = null, maxCadence = null, cadenceUnit = null, avgPower = null, maxPower = null, totalAscentM = null, totalDescentM = null, calories = null,
            deviceTrainingLoad = null, device = null, laps = emptyList(), samples = Samples(time, columns),
        )
    }

    private fun read(bytes: ByteArray): Pair<Sport, List<Point>> {
        // Nothing outside the file is ever read for it.
        val factory = XMLInputFactory.newFactory().apply {
            setProperty(XMLInputFactory.SUPPORT_DTD, false)
            setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        }
        var sport = Sport.RUNNING
        val points = ArrayList<Point>()
        var point: Point? = null
        val text = StringBuilder()
        val xml = factory.createXMLStreamReader(ByteArrayInputStream(bytes))
        while (xml.hasNext()) when (xml.next()) {
            XMLStreamConstants.START_ELEMENT -> {
                text.clear()
                if (xml.localName == "trkpt") {
                    val lat = xml.getAttributeValue(null, "lat")?.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                    val lng = xml.getAttributeValue(null, "lon")?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                    if (points.size >= MOST_POINTS) throw FitFileException("This GPX file is longer than an activity.")
                    point = if (lat != null && lng != null) Point(lat, lng).also { points += it } else null
                }
            }
            XMLStreamConstants.CHARACTERS -> if (text.length < LONGEST) text.append(xml.text)
            XMLStreamConstants.END_ELEMENT -> {
                val value = text.toString().trim()
                when (xml.localName) {
                    "trkpt" -> point = null
                    "type" -> if (point == null) sport = sport(value)
                    "time" -> point?.at = Instant.parseOrNull(value)
                    "ele" -> point?.altitude = number(value, -500.0..9_000.0)
                    "hr" -> point?.heart = number(value, 20.0..260.0)
                    "cad" -> point?.cadence = number(value, 0.0..300.0)
                }
                text.clear()
            }
        }
        return sport to points
    }

    private fun number(text: String, within: ClosedFloatingPointRange<Double>) = text.toDoubleOrNull()?.takeIf { it in within } ?: Double.NaN

    /** In words, or as the numbers Strava used to write. */
    private fun sport(type: String) = when (type.lowercase()) {
        "1", "cycling", "ride", "biking", "road_biking", "mountain_biking" -> Sport.CYCLING
        "4", "hiking", "hike" -> Sport.HIKING
        "10", "walking", "walk" -> Sport.WALKING
        else -> Sport.RUNNING
    }

    private fun meters(a: Point, b: Point): Double {
        val r = PI / 180
        val h = sin((b.lat - a.lat) * r / 2).pow(2) + cos(a.lat * r) * cos(b.lat * r) * sin((b.lng - a.lng) * r / 2).pow(2)
        return 2 * 6_371_000.0 * asin(sqrt(h.coerceAtMost(1.0)))
    }

    private const val HEAD = 2_048
    private const val LONGEST = 200
    private const val MOST_POINTS = 500_000
    private const val MOST_S = 7 * 24 * 3600.0
}
