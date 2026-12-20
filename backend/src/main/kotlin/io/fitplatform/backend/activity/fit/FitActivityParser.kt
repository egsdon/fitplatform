package io.fitplatform.backend.activity.fit

import com.garmin.fit.DateTime
import com.garmin.fit.Decode
import com.garmin.fit.File
import com.garmin.fit.FitDecoder
import com.garmin.fit.FitRuntimeException
import com.garmin.fit.GarminProduct
import com.garmin.fit.LapMesg
import com.garmin.fit.Manufacturer
import com.garmin.fit.RecordMesg
import com.garmin.fit.SessionMesg
import com.garmin.fit.SubSport
import io.fitplatform.contracts.api.activity.CadenceUnit
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import java.io.ByteArrayInputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/** The file can't be imported; [message] is shown to the user. */
class FitFileException(message: String) : RuntimeException(message)

data class ParsedDevice(val manufacturer: String, val product: String?, val softwareVersion: String?)

data class ParsedLap(
    val startAt: Instant,
    val elapsedS: Double?,
    val timerS: Double?,
    val distanceM: Double?,
    val avgSpeedMps: Double?,
    val maxSpeedMps: Double?,
    val avgHr: Int?,
    val maxHr: Int?,
    val avgCadence: Double?,
    val totalAscentM: Double?,
    val totalDescentM: Double?,
    val calories: Int?,
    val trigger: String?,
    val workoutStepIndex: Int?,
)

/**
 * Per-sample data in columns. [time] is seconds from the activity start. Each column has the same length;
 * `NaN` means the device recorded no value for that sample. Columns with no values at all are left out.
 */
class Samples(val time: DoubleArray, val columns: Map<StreamMetric, DoubleArray>) {
    val size get() = time.size
    operator fun get(metric: StreamMetric): DoubleArray? = if (metric == StreamMetric.TIME_OFFSET) time else columns[metric]
}

/** Everything taken from the file as recorded. Derived metrics are computed separately (ActivityMetrics). */
data class ParsedActivity(
    val sport: Sport,
    val subSport: String?,
    val fitSport: String?,
    val startAt: Instant,
    val utcOffsetS: Int?,
    val elapsedS: Double?,
    val timerS: Double?,
    val distanceM: Double?,
    val avgSpeedMps: Double?,
    val maxSpeedMps: Double?,
    val avgHr: Int?,
    val maxHr: Int?,
    val avgCadence: Double?,
    val maxCadence: Double?,
    val cadenceUnit: CadenceUnit?,
    val avgPower: Int?,
    val maxPower: Int?,
    val totalAscentM: Double?,
    val totalDescentM: Double?,
    val calories: Int?,
    val deviceTrainingLoad: Double?,
    val device: ParsedDevice?,
    val laps: List<ParsedLap>,
    val samples: Samples,
)

/** Reads activity FIT files with Garmin's official FIT SDK. */
object FitActivityParser {

    private const val SEMICIRCLES_TO_DEGREES = 180.0 / 2147483648.0 // 2^31
    private val FOOT_SPORTS = setOf(Sport.RUNNING, Sport.WALKING, Sport.HIKING)

    /** FIT files carry the ASCII signature ".FIT" at bytes 8..11 of the header. */
    fun looksLikeFit(bytes: ByteArray): Boolean =
        bytes.size >= 14 && bytes[8] == '.'.code.toByte() && bytes[9] == 'F'.code.toByte() &&
            bytes[10] == 'I'.code.toByte() && bytes[11] == 'T'.code.toByte()

    fun parse(bytes: ByteArray): ParsedActivity {
        if (!looksLikeFit(bytes)) throw FitFileException("Not a FIT file.")
        val intact = try {
            Decode().checkFileIntegrity(ByteArrayInputStream(bytes))
        } catch (_: FitRuntimeException) {
            false
        }
        if (!intact) throw FitFileException("The file is damaged or incomplete (its checksum does not match).")
        val messages = try {
            FitDecoder().decode(ByteArrayInputStream(bytes))
        } catch (e: FitRuntimeException) {
            throw FitFileException("The file could not be read: ${e.message}")
        }

        val fileType = messages.fileIdMesgs.firstOrNull()?.type
        if (fileType != File.ACTIVITY) {
            throw FitFileException(
                "This FIT file is not an activity (it is ${fileType?.name?.lowercase() ?: "of unknown type"}). " +
                    "Only recorded activities can be imported.",
            )
        }
        val sessions = messages.sessionMesgs.filter { it.startTime != null }.sortedBy { it.startTime.timestamp }
        if (sessions.isEmpty()) throw FitFileException("The activity has no session summary, so it can't be imported.")

        val sessionSports = sessions.map { mapSport(it) }
        val sport = sessionSports.distinct().singleOrNull() ?: Sport.MULTISPORT
        val cadenceUnit = when (sport) {
            in FOOT_SPORTS -> CadenceUnit.STEPS_PER_MIN
            Sport.MULTISPORT -> null // mixed units; not reported
            else -> CadenceUnit.RPM
        }
        val startAt = sessions.first().startTime.toInstant()

        val single = sessions.singleOrNull()
        val timerTotal = sessions.sumOrNull { it.totalTimerTime?.toDouble() }
        val distanceTotal = sessions.sumOrNull { it.totalDistance?.toDouble() }

        return ParsedActivity(
            sport = sport,
            subSport = single?.subSport?.takeUnless { it == SubSport.GENERIC || it == SubSport.INVALID }?.name,
            fitSport = sessions.first().sport?.name,
            startAt = startAt,
            utcOffsetS = utcOffset(messages.activityMesgs.firstOrNull()),
            elapsedS = sessions.sumOrNull { it.totalElapsedTime?.toDouble() },
            timerS = timerTotal,
            distanceM = distanceTotal,
            avgSpeedMps = if (single != null) {
                (single.enhancedAvgSpeed ?: single.avgSpeed)?.toDouble()
            } else {
                ratio(distanceTotal, timerTotal)
            },
            maxSpeedMps = sessions.maxOrNull { (it.enhancedMaxSpeed ?: it.maxSpeed)?.toDouble() },
            avgHr = sessions.timeWeighted { it.avgHeartRate?.toDouble()?.takeIf { hr -> hr > 0 } }?.roundToInt(),
            maxHr = sessions.maxOrNull { it.maxHeartRate?.toDouble()?.takeIf { hr -> hr > 0 } }?.toInt(),
            avgCadence = if (cadenceUnit == null) null else sessions.timeWeighted { cadence(it.avgCadence, it.avgFractionalCadence, cadenceUnit) },
            maxCadence = if (cadenceUnit == null) null else sessions.maxOrNull { cadence(it.maxCadence, it.maxFractionalCadence, cadenceUnit) },
            cadenceUnit = cadenceUnit,
            avgPower = sessions.timeWeighted { it.avgPower?.toDouble() }?.roundToInt(),
            maxPower = sessions.maxOrNull { it.maxPower?.toDouble() }?.toInt(),
            totalAscentM = sessions.sumOrNull { it.totalAscent?.toDouble() },
            totalDescentM = sessions.sumOrNull { it.totalDescent?.toDouble() },
            calories = sessions.sumOrNull { it.totalCalories?.toDouble() }?.roundToInt(),
            deviceTrainingLoad = sessions.sumOrNull { it.trainingLoadPeak?.toDouble() },
            device = device(messages),
            laps = messages.lapMesgs.filter { it.startTime != null }.sortedBy { it.startTime.timestamp }
                .map { lap(it, if (sport == Sport.MULTISPORT) lapCadenceUnit(it) else cadenceUnit) },
            samples = samples(messages.recordMesgs, startAt, cadenceUnit),
        ).withoutUnmeasuredMovement()
    }

    /**
     * Watches write distance 0 all through sports they don't measure distance in, such as strength training.
     * When nothing in the file ever moved, those zeros mean "not measured", so distance and speed are left out.
     */
    private fun ParsedActivity.withoutUnmeasuredMovement(): ParsedActivity {
        val movement = listOf(StreamMetric.DISTANCE, StreamMetric.SPEED)
        val moved = listOf(distanceM, avgSpeedMps, maxSpeedMps).any { it != null && it > 0 } ||
            laps.any { lap -> listOf(lap.distanceM, lap.avgSpeedMps, lap.maxSpeedMps).any { it != null && it > 0 } } ||
            movement.any { metric -> samples[metric]?.any { it > 0 } == true }
        if (moved) return this
        return copy(
            distanceM = null,
            avgSpeedMps = null,
            maxSpeedMps = null,
            laps = laps.map { it.copy(distanceM = null, avgSpeedMps = null, maxSpeedMps = null) },
            samples = Samples(samples.time, samples.columns - movement.toSet()),
        )
    }

    private fun mapSport(session: SessionMesg): Sport = when (session.sport?.name) {
        "RUNNING" -> Sport.RUNNING
        "CYCLING", "E_BIKING" -> Sport.CYCLING
        "SWIMMING" -> Sport.SWIMMING
        "WALKING" -> Sport.WALKING
        "HIKING" -> Sport.HIKING
        "TRAINING" -> if (session.subSport == SubSport.STRENGTH_TRAINING) Sport.STRENGTH else Sport.OTHER
        else -> Sport.OTHER
    }

    private fun lapCadenceUnit(lap: LapMesg): CadenceUnit? = when (lap.sport?.name) {
        "RUNNING", "WALKING", "HIKING" -> CadenceUnit.STEPS_PER_MIN
        null -> null
        else -> CadenceUnit.RPM
    }

    /** FIT running cadence counts one foot (strides/min); steps/min counts both. */
    private fun cadence(whole: Short?, fraction: Float?, unit: CadenceUnit?): Double? {
        val c = whole?.toDouble()?.takeIf { it > 0 } ?: return null
        val value = c + (fraction?.toDouble() ?: 0.0)
        return if (unit == CadenceUnit.STEPS_PER_MIN) value * 2 else value
    }

    /** `local_timestamp - timestamp`, rounded to the 15-minute grid every real UTC offset is on. */
    private fun utcOffset(activity: com.garmin.fit.ActivityMesg?): Int? {
        val local = activity?.localTimestamp ?: return null
        val utc = activity.timestamp?.timestamp ?: return null
        val raw = local - utc
        if (abs(raw) > 14 * 3600 + 60) return null
        return ((raw / 900.0).roundToInt() * 900)
    }

    private fun device(messages: com.garmin.fit.FitMessages): ParsedDevice? {
        val fileId = messages.fileIdMesgs.firstOrNull() ?: return null
        val manufacturerId = fileId.manufacturer ?: return null
        val manufacturer = Manufacturer.getStringFromValue(manufacturerId).takeIf { it.isNotBlank() }
            ?: manufacturerId.toString()
        val product = fileId.productName?.takeIf { it.isNotBlank() }
            ?: fileId.garminProduct?.takeIf { manufacturerId == Manufacturer.GARMIN }
                ?.let { GarminProduct.getStringFromValue(it).takeIf(String::isNotBlank) }
            ?: fileId.product?.toString()
        // device_index 0 is the device that created the file.
        val software = messages.deviceInfoMesgs.firstOrNull { it.deviceIndex?.toInt() == 0 }?.softwareVersion
            ?.let { "%.2f".format(java.util.Locale.ROOT, it) }
        return ParsedDevice(manufacturer, product, software)
    }

    private fun lap(m: LapMesg, unit: CadenceUnit?) = ParsedLap(
        startAt = m.startTime.toInstant(),
        elapsedS = m.totalElapsedTime?.toDouble(),
        timerS = m.totalTimerTime?.toDouble(),
        distanceM = m.totalDistance?.toDouble(),
        avgSpeedMps = (m.enhancedAvgSpeed ?: m.avgSpeed)?.toDouble(),
        maxSpeedMps = (m.enhancedMaxSpeed ?: m.maxSpeed)?.toDouble(),
        avgHr = m.avgHeartRate?.toInt()?.takeIf { it > 0 },
        maxHr = m.maxHeartRate?.toInt()?.takeIf { it > 0 },
        avgCadence = if (unit == null) null else cadence(m.avgCadence, m.avgFractionalCadence, unit),
        totalAscentM = m.totalAscent?.toDouble(),
        totalDescentM = m.totalDescent?.toDouble(),
        calories = m.totalCalories,
        trigger = m.lapTrigger?.name,
        workoutStepIndex = m.wktStepIndex,
    )

    private fun samples(records: List<RecordMesg>, startAt: Instant, cadenceUnit: CadenceUnit?): Samples {
        val sorted = records.filter { it.timestamp != null }.sortedBy { it.timestamp.timestamp }
        val n = sorted.size
        val startSeconds = startAt.epochSeconds
        val time = DoubleArray(n)
        val cols = linkedMapOf<StreamMetric, DoubleArray>()
        fun col(metric: StreamMetric) = cols.getOrPut(metric) { DoubleArray(n) { Double.NaN } }

        sorted.forEachIndexed { i, r ->
            time[i] = (r.timestamp.toInstant().epochSeconds - startSeconds).toDouble()
            val lat = r.positionLat?.let { it * SEMICIRCLES_TO_DEGREES }
            val lng = r.positionLong?.let { it * SEMICIRCLES_TO_DEGREES }
            if (lat != null && lng != null && abs(lat) <= 90 && abs(lng) <= 180) {
                col(StreamMetric.LAT)[i] = lat
                col(StreamMetric.LNG)[i] = lng
            }
            r.distance?.let { col(StreamMetric.DISTANCE)[i] = it.toDouble() }
            (r.enhancedSpeed ?: r.speed)?.let { col(StreamMetric.SPEED)[i] = it.toDouble() }
            r.heartRate?.toInt()?.takeIf { it > 0 }?.let { col(StreamMetric.HR)[i] = it.toDouble() }
            if (cadenceUnit != null) {
                cadence(r.cadence, r.fractionalCadence, cadenceUnit)?.let { col(StreamMetric.CADENCE)[i] = it }
            }
            (r.enhancedAltitude ?: r.altitude)?.let { col(StreamMetric.ALTITUDE)[i] = it.toDouble() }
            r.power?.let { col(StreamMetric.POWER)[i] = it.toDouble() }
            r.temperature?.let { col(StreamMetric.TEMPERATURE)[i] = it.toDouble() }
        }
        return Samples(time, cols)
    }

    private fun DateTime.toInstant(): Instant = instant.toKotlinInstant()

    private fun ratio(a: Double?, b: Double?): Double? = if (a != null && b != null && b > 0) a / b else null

    private inline fun <T> List<T>.sumOrNull(f: (T) -> Double?): Double? =
        mapNotNull(f).takeIf { it.isNotEmpty() }?.sum()

    private inline fun <T> List<T>.maxOrNull(f: (T) -> Double?): Double? = mapNotNull(f).maxOrNull()

    /** Average of per-session averages, weighted by each session's timer time. */
    private inline fun List<SessionMesg>.timeWeighted(f: (SessionMesg) -> Double?): Double? {
        var weighted = 0.0
        var weight = 0.0
        for (s in this) {
            val v = f(s) ?: continue
            val w = s.totalTimerTime?.toDouble()?.takeIf { it > 0 } ?: if (size == 1) 1.0 else continue
            weighted += v * w
            weight += w
        }
        return if (weight > 0) weighted / weight else null
    }
}
