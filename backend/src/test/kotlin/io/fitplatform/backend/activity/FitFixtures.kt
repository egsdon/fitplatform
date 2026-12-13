package io.fitplatform.backend.activity

import com.garmin.fit.Activity
import com.garmin.fit.DateTime
import com.garmin.fit.DeviceInfoMesg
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
import com.garmin.fit.Sport
import com.garmin.fit.SubSport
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
    )

    private const val DEGREES_TO_SEMICIRCLES = 2147483648.0 / 180.0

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
            manufacturer = Manufacturer.GARMIN
            garminProduct = GarminProduct.FR965
            serialNumber = 3_456_789_012L
            timeCreated = dt(spec.start)
        }
        messages += DeviceInfoMesg().apply {
            timestamp = dt(spec.start)
            deviceIndex = 0
            softwareVersion = 19.21f
        }
        for ((t, d, hr) in samples) {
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
                    positionLong = (20.45 * DEGREES_TO_SEMICIRCLES).toInt()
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
