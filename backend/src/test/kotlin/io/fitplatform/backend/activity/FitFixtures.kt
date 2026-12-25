package io.fitplatform.backend.activity

import com.garmin.fit.Activity
import com.garmin.fit.CRC
import com.garmin.fit.DateTime
import com.garmin.fit.DeviceInfoMesg
import com.garmin.fit.ExerciseCategory
import com.garmin.fit.File
import com.garmin.fit.FileEncoder
import com.garmin.fit.FileIdMesg
import com.garmin.fit.Fit
import com.garmin.fit.GarminProduct
import com.garmin.fit.LapMesg
import com.garmin.fit.LapTrigger
import com.garmin.fit.Manufacturer
import com.garmin.fit.Mesg
import com.garmin.fit.RecordMesg
import com.garmin.fit.SessionMesg
import com.garmin.fit.SetMesg
import com.garmin.fit.SetType
import com.garmin.fit.Sport
import com.garmin.fit.SubSport
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.time.Instant
import kotlin.math.roundToLong

/**
 * Builds FIT files with Garmin's SDK encoder, so tests know every value exactly.
 *
 * The default is a 5.2 km run at exactly 5:00/km (10/3 m/s), one sample per second, with the watch paused
 * for 61 s at 2.5 km: elapsed 1621 s, timer and moving time 1560 s. Heart rate 140 before the pause and
 * 160 after; altitude rises 1 m per 100 m; cadence 85.5 strides/min (171 steps/min); a straight line north.
 */
object FitFixtures {

    data class Spec(
        val start: Instant = Instant.parse("2026-12-01T06:30:00Z"),
        val sport: Sport = Sport.RUNNING,
        val subSport: SubSport = SubSport.GENERIC,
        val utcOffsetS: Long? = 3600,
        val speedMps: Double = 10.0 / 3,
        val distanceM: Double = 5200.0,
        val pauseAtM: Double? = 2500.0,
        val pauseS: Long = 61,
        val hrBefore: Int? = 140,
        val hrAfter: Int? = 160,
        val gps: Boolean = true,
        val cadence: Short? = 85,
        val fractionalCadence: Float? = 0.5f,
        val power: Int? = null,
        val trainingLoadPeak: Float? = 85f,
        val fileType: File = File.ACTIVITY,
        /** Recorded on a Garmin FR965; otherwise on a Wahoo bike computer. */
        val garmin: Boolean = true,
        /** The last sample first, as no watch writes them. */
        val backwards: Boolean = false,
    )

    private const val DEGREES_TO_SEMICIRCLES = 2147483648.0 / 180.0

    /** [n] samples of nothing but a time, five bytes each. */
    fun samplesOnly(n: Int): ByteArray {
        val body = ByteBuffer.allocate(12 + n * 5).order(ByteOrder.LITTLE_ENDIAN)
        // What a sample (message 20) looks like: one field, the time (253), a whole number of 4 bytes.
        body.put(0x40).put(0).put(0).putShort(20).put(1).put(253.toByte()).put(4).put(0x86.toByte())
        repeat(n) { body.put(0).putInt(1_100_000_000 + it) }
        val data = body.array().copyOf(body.position())
        val head = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN).put(14).put(0x20).putShort(2100).putInt(data.size).put(".FIT".toByteArray())
        head.putShort(crc(head.array().copyOf(12)).toShort())
        val file = head.array() + data
        return file + ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(crc(file).toShort()).array()
    }

    private fun crc(bytes: ByteArray) = bytes.fold(0) { crc, b -> CRC.get16(crc, b) }

    fun activity(spec: Spec = Spec()): ByteArray {
        val v = spec.speedMps
        val samples = mutableListOf<Triple<Long, Double, Int?>>() // time offset, distance, hr
        val pauseAt = spec.pauseAtM
        if (pauseAt != null) {
            val tPause = (pauseAt / v).roundToLong()
            for (t in 0..tPause) samples += Triple(t, v * t, spec.hrBefore)
            val tResume = tPause + spec.pauseS
            val tEnd = tResume + ((spec.distanceM - pauseAt) / v).roundToLong()
            for (t in tResume..tEnd) samples += Triple(t, pauseAt + v * (t - tResume), spec.hrAfter)
        } else {
            val tEnd = (spec.distanceM / v).roundToLong()
            for (t in 0..tEnd) samples += Triple(t, v * t, spec.hrBefore)
        }
        val end = spec.start.plusSeconds(samples.last().first)
        val elapsed = samples.last().first.toFloat()
        val timer = (elapsed - if (pauseAt != null) spec.pauseS else 0).toFloat()

        val messages = mutableListOf<Mesg>()
        messages += FileIdMesg().apply {
            type = spec.fileType
            if (spec.garmin) {
                manufacturer = Manufacturer.GARMIN
                garminProduct = GarminProduct.FR965
            } else {
                manufacturer = Manufacturer.WAHOO_FITNESS
            }
            serialNumber = 3_456_789_012L
            timeCreated = dt(spec.start)
        }
        messages += DeviceInfoMesg().apply {
            timestamp = dt(spec.start)
            deviceIndex = 0
            softwareVersion = 19.21f
        }
        for ((t, d, hr) in if (spec.backwards) samples.reversed() else samples) {
            messages += RecordMesg().apply {
                timestamp = dt(spec.start.plusSeconds(t))
                distance = d.toFloat()
                speed = v.toFloat()
                enhancedAltitude = (100 + d / 100).toFloat()
                if (hr != null) heartRate = hr.toShort()
                spec.cadence?.let { cadence = it }
                spec.fractionalCadence?.let { fractionalCadence = it }
                spec.power?.let { power = it }
                if (spec.gps) {
                    positionLat = ((44.8 + d / 111_320.0) * DEGREES_TO_SEMICIRCLES).toInt()
                    positionLong = (10.33 * DEGREES_TO_SEMICIRCLES).toInt()
                }
            }
        }
        if (pauseAt != null) {
            val tPause = (pauseAt / v).roundToLong()
            messages += lap(spec.start, spec.start.plusSeconds(tPause), tPause.toFloat(), tPause.toFloat(), pauseAt, LapTrigger.MANUAL)
            val resume = spec.start.plusSeconds(tPause + spec.pauseS)
            messages += lap(resume, end, (elapsed - tPause - spec.pauseS), (elapsed - tPause - spec.pauseS), spec.distanceM - pauseAt, LapTrigger.SESSION_END)
        } else {
            messages += lap(spec.start, end, elapsed, timer, spec.distanceM, LapTrigger.SESSION_END)
        }
        messages += SessionMesg().apply {
            timestamp = dt(end)
            startTime = dt(spec.start)
            sport = spec.sport
            subSport = spec.subSport
            totalElapsedTime = elapsed
            totalTimerTime = timer
            totalDistance = spec.distanceM.toFloat()
            avgSpeed = v.toFloat()
            maxSpeed = v.toFloat()
            spec.hrBefore?.let { avgHeartRate = 151; maxHeartRate = (spec.hrAfter ?: it).toShort() }
            spec.cadence?.let { avgCadence = it; maxCadence = it }
            spec.fractionalCadence?.let { avgFractionalCadence = it; maxFractionalCadence = it }
            spec.power?.let { avgPower = it; maxPower = it }
            totalAscent = (spec.distanceM / 100).toInt()
            totalDescent = 0
            totalCalories = 400
            spec.trainingLoadPeak?.let { trainingLoadPeak = it }
            numLaps = if (pauseAt != null) 2 else 1
        }
        messages += com.garmin.fit.ActivityMesg().apply {
            timestamp = dt(end)
            totalTimerTime = timer
            numSessions = 1
            type = Activity.MANUAL
            spec.utcOffsetS?.let { localTimestamp = dt(end).timestamp + it }
        }
        return encode(messages)
    }

    /** One block of [intervalRun]: run at [speedMps] for [seconds], heart rate heading for [hrTarget]. */
    private class Block(val seconds: Int, val speedMps: Double, val hrTarget: Double, val strides: Short)

    /**
     * A 7.3 km interval session that looks like a real recording, for chart and UI checks: 1.5 km warm-up at
     * 3.0 m/s, 4 × (800 m at 4.0 m/s + 400 m jog at 2.5 m/s), 1 km cool-down at 2.5 m/s, one lap per block.
     * Distances land exactly on whole seconds (2340 s in all). Heart rate follows each block's target with a
     * 20 s lag; altitude rolls ±12 m every 1.8 km; the route goes round a 2 km stadium-shaped loop.
     */
    fun intervalRun(start: Instant = Instant.parse("2026-12-10T16:45:00Z")): ByteArray {
        val blocks = buildList {
            add(Block(500, 3.0, 135.0, 82))
            repeat(4) {
                add(Block(200, 4.0, 172.0, 90))
                add(Block(160, 2.5, 148.0, 79))
            }
            add(Block(400, 2.5, 138.0, 79))
        }
        val messages = mutableListOf<Mesg>()
        messages += FileIdMesg().apply {
            type = File.ACTIVITY
            manufacturer = Manufacturer.GARMIN
            garminProduct = GarminProduct.FR965
            serialNumber = 3_456_789_012L
            timeCreated = dt(start)
        }
        messages += DeviceInfoMesg().apply {
            timestamp = dt(start)
            deviceIndex = 0
            softwareVersion = 19.21f
        }
        var t = 0L
        var d = 0.0
        var hr = 100.0
        var ascent = 0.0
        var descent = 0.0
        var lastAlt = altitudeAt(0.0)
        val hrs = mutableListOf<Double>()
        val laps = mutableListOf<LapMesg>()
        blocks.forEachIndexed { b, block ->
            val lapStart = t
            val lapStartD = d
            val lapHrs = mutableListOf<Double>()
            for (step in 0 until block.seconds + if (b == blocks.lastIndex) 1 else 0) {
                val alt = altitudeAt(d)
                if (alt > lastAlt) ascent += alt - lastAlt else descent += lastAlt - alt
                lastAlt = alt
                hrs += hr
                lapHrs += hr
                val (lat, lng) = stadium(d)
                messages += RecordMesg().apply {
                    timestamp = dt(start.plusSeconds(t))
                    distance = d.toFloat()
                    speed = block.speedMps.toFloat()
                    enhancedAltitude = alt.toFloat()
                    heartRate = hr.toInt().toShort()
                    cadence = block.strides
                    positionLat = (lat * DEGREES_TO_SEMICIRCLES).toInt()
                    positionLong = (lng * DEGREES_TO_SEMICIRCLES).toInt()
                }
                if (step < block.seconds) {
                    t += 1
                    d += block.speedMps
                    hr += (block.hrTarget - hr) / 20
                }
            }
            val trigger = if (b == blocks.lastIndex) LapTrigger.SESSION_END else LapTrigger.MANUAL
            val seconds = (t - lapStart).toFloat()
            // Real watches also record each lap's average speed, heart rate and cadence.
            laps += lap(start.plusSeconds(lapStart), start.plusSeconds(t), seconds, seconds, d - lapStartD, trigger).apply {
                avgSpeed = block.speedMps.toFloat()
                avgHeartRate = lapHrs.average().toInt().toShort()
                maxHeartRate = lapHrs.max().toInt().toShort()
                avgCadence = block.strides
            }
        }
        messages += laps
        val end = start.plusSeconds(t)
        messages += SessionMesg().apply {
            timestamp = dt(end)
            startTime = dt(start)
            sport = Sport.RUNNING
            subSport = SubSport.GENERIC
            totalElapsedTime = t.toFloat()
            totalTimerTime = t.toFloat()
            totalDistance = d.toFloat()
            avgSpeed = (d / t).toFloat()
            maxSpeed = 4.0f
            avgHeartRate = hrs.average().toInt().toShort()
            maxHeartRate = hrs.max().toInt().toShort()
            avgCadence = 83
            maxCadence = 90
            totalAscent = ascent.toInt()
            totalDescent = descent.toInt()
            totalCalories = 560
            trainingLoadPeak = 128f // the watch's own figure; the server calculates its own next to it
            numLaps = laps.size
        }
        messages += com.garmin.fit.ActivityMesg().apply {
            timestamp = dt(end)
            totalTimerTime = t.toFloat()
            numSessions = 1
            type = Activity.MANUAL
            localTimestamp = dt(end).timestamp + 3600
        }
        return encode(messages)
    }

    /** A run along [points], a sample every two seconds: [mps] on the whole, a little faster and slower on the way, with a heart rate that rises. */
    fun along(points: List<Pair<Double, Double>>, start: Instant, mps: Double, hr: Int = 146): ByteArray {
        val at = points.runningFold(0.0 to points.first()) { (d, a), b -> d + Math.hypot((b.first - a.first) * 111_320, (b.second - a.second) * 111_320 * kotlin.math.cos(Math.toRadians(a.first))) to b }.drop(1)
        val length = at.last().first
        val messages = mutableListOf<Mesg>(
            FileIdMesg().apply {
                type = File.ACTIVITY
                manufacturer = Manufacturer.DEVELOPMENT
                timeCreated = dt(start)
            },
        )
        var t = 0L
        var d = 0.0
        var i = 0
        var climbed = 0.0
        while (d < length) {
            while (at[i + 1].first < d) i++
            val (from, a) = at[i]
            val (to, b) = at[i + 1]
            val part = if (to > from) (d - from) / (to - from) else 0.0
            val v = mps * (1 + 0.06 * kotlin.math.sin(d / 420) + 0.03 * kotlin.math.sin(d / 97))
            messages += RecordMesg().apply {
                timestamp = dt(start.plusSeconds(t))
                distance = d.toFloat()
                speed = v.toFloat()
                enhancedAltitude = (altitudeAt(d) / 4).toFloat()
                heartRate = (hr - 32 * kotlin.math.exp(-t / 150.0) + 14 * d / length + 4 * kotlin.math.sin(d / 420)).toInt().toShort()
                cadence = 84
                positionLat = ((a.first + (b.first - a.first) * part) * DEGREES_TO_SEMICIRCLES).toInt()
                positionLong = ((a.second + (b.second - a.second) * part) * DEGREES_TO_SEMICIRCLES).toInt()
            }
            climbed += maxOf(0.0, altitudeAt(d + v * 2) - altitudeAt(d)) / 4
            t += 2
            d += v * 2
        }
        val end = start.plusSeconds(t)
        messages += lap(start, end, t.toFloat(), t.toFloat(), length, LapTrigger.SESSION_END)
        messages += SessionMesg().apply {
            timestamp = dt(end)
            startTime = dt(start)
            sport = Sport.RUNNING
            subSport = SubSport.GENERIC
            totalElapsedTime = t.toFloat()
            totalTimerTime = t.toFloat()
            totalDistance = length.toFloat()
            avgHeartRate = (hr + 6).toShort()
            maxHeartRate = (hr + 18).toShort()
            avgCadence = 84
            totalAscent = climbed.toInt()
            totalCalories = (length / 1000 * 66).toInt()
            numLaps = 1
        }
        return encode(messages)
    }

    private fun altitudeAt(d: Double) = 120 + 12 * kotlin.math.sin(2 * kotlin.math.PI * d / 1800)

    /** A point [d] meters along a 2 km loop: two 500 m straights joined by two 500 m half circles. */
    private fun stadium(d: Double): Pair<Double, Double> {
        val r = 500 / kotlin.math.PI
        val s = d % 2000
        val (x, y) = when {
            s < 500 -> (s - 250) to -r
            s < 1000 -> { val a = (s - 500) / r - kotlin.math.PI / 2; (250 + r * kotlin.math.cos(a)) to (r * kotlin.math.sin(a)) }
            s < 1500 -> (250 - (s - 1000)) to r
            else -> { val a = (s - 1500) / r + kotlin.math.PI / 2; (-250 + r * kotlin.math.cos(a)) to (r * kotlin.math.sin(a)) }
        }
        val lat = 44.8 + y / 111_320.0
        return lat to 10.33 + x / (111_320.0 * kotlin.math.cos(Math.toRadians(44.8)))
    }

    /**
     * A 40-minute strength session as a Garmin watch writes it: heart rate every 10 s, and distance and speed
     * fixed at 0 because the watch doesn't measure them in this sport.
     */
    fun strengthSession(start: Instant = Instant.parse("2026-12-08T17:00:00Z"), elapsedS: Long = 2400): ByteArray {
        val end = start.plusSeconds(elapsedS)
        val messages = mutableListOf<Mesg>()
        messages += FileIdMesg().apply {
            type = File.ACTIVITY
            manufacturer = Manufacturer.GARMIN
            garminProduct = GarminProduct.FR965
            serialNumber = 3_456_789_012L
            timeCreated = dt(start)
        }
        for (t in 0..elapsedS step 10) {
            messages += RecordMesg().apply {
                timestamp = dt(start.plusSeconds(t))
                distance = 0f
                enhancedSpeed = 0f
                heartRate = (100 + t / 10 % 40).toShort()
            }
        }
        // Two bench presses the watch knew, one it wasn't sure of, each with a rest after it; no weight, as nobody typed one.
        listOf(ExerciseCategory.BENCH_PRESS to 10, ExerciseCategory.BENCH_PRESS to 8, ExerciseCategory.UNKNOWN to 12).forEachIndexed { i, (kind, reps) ->
            messages += SetMesg().apply {
                timestamp = dt(start.plusSeconds(i * 120L + 40))
                setType = SetType.ACTIVE
                duration = 35.4f
                repetitions = reps
                weight = 0f
                setCategory(0, kind)
                setCategory(1, ExerciseCategory.ROW)
            }
            messages += SetMesg().apply {
                timestamp = dt(start.plusSeconds(i * 120L + 120))
                setType = SetType.REST
                duration = 80f
            }
        }
        messages += lap(start, end, elapsedS.toFloat(), elapsedS.toFloat(), 0.0, LapTrigger.SESSION_END)
        messages += SessionMesg().apply {
            timestamp = dt(end)
            startTime = dt(start)
            sport = Sport.TRAINING
            subSport = SubSport.STRENGTH_TRAINING
            totalElapsedTime = elapsedS.toFloat()
            totalTimerTime = elapsedS.toFloat()
            totalDistance = 0f
            enhancedAvgSpeed = 0f
            enhancedMaxSpeed = 0f
            avgHeartRate = 119
            maxHeartRate = 139
            totalCalories = 260
            numLaps = 1
        }
        return encode(messages)
    }

    /** A valid FIT file that is a planned workout, not a recorded activity. */
    fun workoutFile(): ByteArray = encode(
        listOf(
            FileIdMesg().apply {
                type = File.WORKOUT
                manufacturer = Manufacturer.GARMIN
                timeCreated = dt(Instant.parse("2026-12-01T06:00:00Z"))
            },
        ),
    )

    private fun lap(start: Instant, end: Instant, elapsed: Float, timer: Float, distance: Double, trigger: LapTrigger) =
        LapMesg().apply {
            timestamp = dt(end)
            startTime = dt(start)
            totalElapsedTime = elapsed
            totalTimerTime = timer
            totalDistance = distance.toFloat()
            lapTrigger = trigger
        }

    private fun dt(instant: Instant) = DateTime(instant)

    private fun encode(messages: List<Mesg>): ByteArray {
        val file = Files.createTempFile("fixture", ".fit")
        try {
            val encoder = FileEncoder(file.toFile(), Fit.ProtocolVersion.V2_0)
            encoder.write(messages)
            encoder.close()
            return Files.readAllBytes(file)
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
