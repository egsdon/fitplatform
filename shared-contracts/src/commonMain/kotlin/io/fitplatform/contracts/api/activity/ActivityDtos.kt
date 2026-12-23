package io.fitplatform.contracts.api.activity

import io.fitplatform.contracts.api.IsoInstantSerializer
import io.fitplatform.contracts.fit.isPhone
import io.fitplatform.contracts.units.Units
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class Sport { RUNNING, CYCLING, SWIMMING, WALKING, HIKING, STRENGTH, MULTISPORT, OTHER }

/** `MANUAL`: typed in, or from a GPX file, which anyone can write. It is in the log but counts for no points, streets or games. */
@Serializable
enum class ActivitySource { FIT_UPLOAD, GARMIN, MANUAL, /** From Apple Health or Health Connect: its numbers, without the way. */ HEALTH }

/**
 * Who produced a derived value. `DEVICE`: the watch or bike computer recorded or computed it.
 * `CALCULATED`: this platform computed it from the recorded data (see `method`).
 */
@Serializable
enum class MetricSource { DEVICE, CALCULATED }

@Serializable
data class SourcedValue(
    val value: Double,
    val source: MetricSource,
    /** How a calculated value was computed, e.g. `edwards-trimp`. */
    val method: String? = null,
)

/** Steps per minute for running, walking and hiking (both feet); revolutions per minute otherwise. */
@Serializable
enum class CadenceUnit { STEPS_PER_MIN, RPM }

@Serializable
data class ActivitySummaryDto(
    val id: String,
    val source: ActivitySource,
    val sport: Sport,
    /** FIT sub-sport name when it adds information, e.g. `TRAIL`, `TREADMILL`, `LAP_SWIMMING`. */
    val subSport: String? = null,
    val name: String,
    @Serializable(with = IsoInstantSerializer::class)
    val startAt: Instant,
    /** Offset of the recording device's local time from UTC at the start; null when the file has no local time. */
    val utcOffsetS: Int? = null,
    val elapsedS: Double? = null,
    /** Calculated: time spent moving (pauses and standing still removed). */
    val movingS: Double? = null,
    val distanceM: Double? = null,
    val avgSpeedMps: Double? = null,
    val avgHr: Int? = null,
    val totalAscentM: Double? = null,
    val trainingLoad: SourcedValue? = null,
    /** Google encoded polyline (precision 5) of a simplified route, for list thumbnails. Null without GPS. */
    val polyline: String? = null,
    val version: Long,
    /** The device that recorded it, when the file or Garmin names one. Shown with the activity (see [garminSourced]). */
    val device: DeviceDto? = null,
    /** Your own words about it. */
    val note: String? = null,
    /** Your photos of it, oldest first: ids to ask `/activities/{id}/photos/{photo}` for. */
    val photos: List<String> = emptyList(),
    /** Nobody else sees it, whoever may see the others. */
    val hidden: Boolean = false,
)

/** `POST /activities`: one added by hand. [distanceM] is left out where there is none, as in strength. */
@Serializable
data class NewActivityRequest(
    val sport: Sport,
    @Serializable(with = IsoInstantSerializer::class) val startAt: Instant,
    val utcOffsetS: Int? = null,
    val durationS: Int,
    val distanceM: Double? = null,
    val name: String? = null,
    val note: String? = null,
)

/** An activity's name and note as they should be; a null or blank note takes it away. [hidden] stays as it is when left out. */
@Serializable
data class ActivityChangeRequest(val name: String, val note: String? = null, val hidden: Boolean? = null) {
    companion object {
        const val MAX_NAME = 100
        const val MAX_NOTE = 1000
    }
}

/**
 * Recorded on a Garmin device, or sent by Garmin. Garmin's API brand guidelines ask that a screen showing such data
 * name its device ("Garmin Forerunner 965", or "Garmin" when the model is unknown), and that what is derived from it
 * say Garmin data contributed.
 */
fun garminSourced(source: ActivitySource, device: DeviceDto?): Boolean =
    source == ActivitySource.GARMIN || device?.manufacturer.equals("garmin", ignoreCase = true)

val ActivitySummaryDto.garminSourced: Boolean get() = garminSourced(source, device)

/** What goes with Garmin-sourced data: "Garmin Forerunner 965", or "Garmin" when the model is unknown. Null for other data. */
fun garminAttribution(source: ActivitySource, device: DeviceDto?): String? = when {
    !garminSourced(source, device) -> null
    device != null && device.manufacturer.equals("garmin", ignoreCase = true) -> device.displayName()
    else -> "Garmin"
}

val ActivitySummaryDto.garminAttribution: String? get() = garminAttribution(source, device)

/** "Garmin Forerunner 965", "Wahoo Fitness": the maker's name in words, then the product, a Garmin one by its name in the shops. */
fun DeviceDto.displayName(): String {
    if (isPhone) return "Phone"
    val maker = manufacturer.split('_', ' ').filter { it.isNotBlank() }
        .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
    val model = product?.takeIf { it.isNotBlank() }?.let { if (maker == "Garmin") garminModel(it) else it }
    return listOfNotNull(maker.ifBlank { null }, model).joinToString(" ")
}

@Serializable
data class DeviceDto(
    val manufacturer: String,
    val product: String? = null,
    val softwareVersion: String? = null,
)

@Serializable
data class LapDto(
    val index: Int,
    @Serializable(with = IsoInstantSerializer::class)
    val startAt: Instant,
    val elapsedS: Double? = null,
    val timerS: Double? = null,
    val distanceM: Double? = null,
    val avgSpeedMps: Double? = null,
    val maxSpeedMps: Double? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val avgCadence: Double? = null,
    val totalAscentM: Double? = null,
    val totalDescentM: Double? = null,
    val calories: Int? = null,
    /** FIT lap trigger, e.g. `MANUAL`, `DISTANCE`, `TIME`, `SESSION_END`. */
    val trigger: String? = null,
    /** Planned-workout step this lap belongs to, when the watch ran a structured workout. */
    val workoutStepIndex: Int? = null,
)

/** Calculated from the distance and time streams. The last split may be shorter than the split length. */
@Serializable
data class SplitDto(
    val index: Int,
    val distanceM: Double,
    val movingS: Double,
    val elapsedS: Double,
    val avgSpeedMps: Double? = null,
    val avgHr: Int? = null,
    /** Altitude at the end of the split minus altitude at its start. */
    val elevationDiffM: Double? = null,
)

@Serializable
enum class EffortType(val distanceM: Double) {
    KM_1(1_000.0),
    MILE_1(Units.METERS_PER_MILE),
    KM_5(5_000.0),
    KM_10(10_000.0),
    HALF_MARATHON(21_097.5),
    MARATHON(42_195.0),
}

/** Fastest stretch of this run covering [EffortType.distanceM], measured in elapsed time. Calculated. */
@Serializable
data class BestEffortDto(
    val type: EffortType,
    val elapsedS: Double,
    /** Seconds from the activity start to the start of the effort. */
    val startOffsetS: Double,
    /** 1 = your fastest ever for this distance, 2 = second fastest, 3 = third; null otherwise, and without GPS. */
    val prRank: Int? = null,
)

@Serializable
enum class StreamMetric { TIME_OFFSET, LAT, LNG, DISTANCE, SPEED, HR, CADENCE, ALTITUDE, POWER, TEMPERATURE }

@Serializable
data class ActivityDetailDto(
    val summary: ActivitySummaryDto,
    /** Timer time: elapsed time minus the periods the watch was paused. */
    val timerS: Double? = null,
    val maxSpeedMps: Double? = null,
    val maxHr: Int? = null,
    val avgCadence: Double? = null,
    val maxCadence: Double? = null,
    val cadenceUnit: CadenceUnit? = null,
    val avgPower: Int? = null,
    val maxPower: Int? = null,
    val totalDescentM: Double? = null,
    val calories: Int? = null,
    /** Training load as computed by the device itself (Garmin: `training_load_peak`), when present. */
    val deviceTrainingLoad: SourcedValue? = null,
    val startLat: Double? = null,
    val startLng: Double? = null,
    val device: DeviceDto? = null,
    val laps: List<LapDto> = emptyList(),
    val splitsKm: List<SplitDto> = emptyList(),
    val splitsMile: List<SplitDto> = emptyList(),
    val bestEfforts: List<BestEffortDto> = emptyList(),
    val availableStreams: List<StreamMetric> = emptyList(),
    /** The shoe it was done in, when set. */
    val shoe: ActivityShoeDto? = null,
    /** Garmin's own training effect, from its activity list; null when Garmin had none. */
    val trainingEffect: TrainingEffectDto? = null,
)

/**
 * How Garmin rated the activity: its aerobic and anaerobic training effect, 0.0 to 5.0, and the label of its main
 * benefit, as Garmin names it: RECOVERY, AEROBIC_BASE, TEMPO, LACTATE_THRESHOLD, VO2MAX, ANAEROBIC_CAPACITY or SPEED,
 * or another name Garmin adds later.
 */
@Serializable
data class TrainingEffectDto(val aerobic: Double? = null, val anaerobic: Double? = null, val label: String? = null)

/**
 * Time-aligned series for charts and maps. Every list has the same length as `TIME_OFFSET`
 * (seconds from the activity start); `null` marks a sample where the device recorded nothing.
 * Long activities are reduced to at most `maxPoints` buckets (mean per bucket; position = bucket midpoint).
 */
@Serializable
data class ActivityStreamsDto(
    val activityId: String,
    val originalSampleCount: Int,
    val cadenceUnit: CadenceUnit? = null,
    val streams: Map<StreamMetric, List<Double?>>,
)

@Serializable
data class ActivityPageDto(
    val items: List<ActivitySummaryDto>,
    /** Pass as `cursor` to get the next (older) page; null on the last page. */
    val nextCursor: String? = null,
)

@Serializable
enum class ImportStatus { IMPORTED, DUPLICATE, FAILED }

@Serializable
data class ImportItemDto(
    val fileName: String,
    val status: ImportStatus,
    /** The new activity, or for a duplicate the activity you already have. */
    val activityId: String? = null,
    val message: String? = null,
)

@Serializable
data class ImportResultDto(
    val imported: Int,
    val duplicates: Int,
    val failed: Int,
    /** Files in a ZIP that are not FIT files (e.g. GPX, TCX, JSON); not imported. */
    val skipped: Int,
    val items: List<ImportItemDto>,
)

@Serializable
data class PersonalRecordDto(
    val type: EffortType,
    val elapsedS: Double,
    val activityId: String,
    val activityName: String,
    @Serializable(with = IsoInstantSerializer::class)
    val achievedAt: Instant,
)

@Serializable
data class LongestActivityDto(
    val distanceM: Double,
    val activityId: String,
    val activityName: String,
    @Serializable(with = IsoInstantSerializer::class)
    val startAt: Instant,
)

/** Running records across all your runs measured outdoors with GPS: best efforts per distance and the longest run. */
@Serializable
data class RecordsDto(
    val bestEfforts: List<PersonalRecordDto>,
    val longestRun: LongestActivityDto? = null,
)
