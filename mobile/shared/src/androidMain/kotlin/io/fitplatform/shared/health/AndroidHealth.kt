package io.fitplatform.shared.health

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Length
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.domain.ActivitySummary
import java.time.Duration
import java.time.Period
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate

private val READ: List<KClass<out Record>> = listOf(
    ExerciseSessionRecord::class, DistanceRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class, HeartRateVariabilityRmssdRecord::class,
    SleepSessionRecord::class, StepsRecord::class, WeightRecord::class,
)
private val WRITTEN: List<KClass<out Record>> = listOf(ExerciseSessionRecord::class, DistanceRecord::class)
private val PERMISSIONS: Set<String> = (READ.map { HealthPermission.getReadPermission(it) } + WRITTEN.map { HealthPermission.getWritePermission(it) }).toSet()

/** Health Connect: what other watches' and apps' makers put there. Only what the person allowed is read. */
class AndroidHealth(private val context: Context) : HealthStore {
    override val apple = false
    override val available: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    private suspend fun allowed(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in client.permissionController.getGrantedPermissions()

    private suspend fun <T : Record> read(type: KClass<T>, range: TimeRangeFilter): List<T> {
        if (!allowed(type)) return emptyList()
        val all = mutableListOf<T>()
        var page: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(type, range, pageToken = page))
            all += r.records
            page = r.pageToken
        } while (page != null && all.size < MOST)
        return all
    }

    override suspend fun days(from: LocalDate, to: LocalDate, zone: TimeZone): List<HealthDayDto> {
        val z = ZoneId.of(zone.id)
        val start = from.toJavaLocalDate().atStartOfDay()
        val end = to.toJavaLocalDate().plusDays(1).atStartOfDay()
        val range = TimeRangeFilter.between(start, end)
        fun day(at: java.time.Instant) = at.atZone(z).toLocalDate()
        // Two apps may each have the night: the longer one.
        val nights = read(SleepSessionRecord::class, range).groupBy { day(it.endTime) }.mapValues { (_, n) -> n.maxBy { Duration.between(it.startTime, it.endTime) } }
        val beats = read(RestingHeartRateRecord::class, range).groupBy { day(it.time) }.mapValues { (_, r) -> r.maxBy { it.time }.beatsPerMinute.toInt() }
        val hrv = read(HeartRateVariabilityRmssdRecord::class, range).groupBy { day(it.time) }.mapValues { (_, r) -> r.map { it.heartRateVariabilityMillis }.average().roundToInt() }
        val weights = read(WeightRecord::class, range).groupBy { day(it.time) }.mapValues { (_, r) -> r.maxBy { it.time }.weight.inKilograms }
        // Added up by Health Connect, which knows when phone and watch counted the same steps.
        val steps = if (!allowed(StepsRecord::class)) emptyMap()
        else client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL), range, Period.ofDays(1)))
            .mapNotNull { g -> g.result[StepsRecord.COUNT_TOTAL]?.toInt()?.takeIf { it > 0 }?.let { g.startTime.toLocalDate() to it } }.toMap()
        return (nights.keys + beats.keys + hrv.keys + weights.keys + steps.keys).sorted().map { d ->
            val n = nights[d]
            fun stage(vararg kinds: Int) = n?.stages?.filter { it.stage in kinds }?.takeIf { it.isNotEmpty() }?.sumOf { Duration.between(it.startTime, it.endTime).seconds }?.toInt()
            val awake = stage(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED)
            HealthDayDto(
                d.toKotlinLocalDate(), sleepSeconds = n?.let { Duration.between(it.startTime, it.endTime).seconds.toInt() - (awake ?: 0) },
                deepSeconds = stage(SleepSessionRecord.STAGE_TYPE_DEEP), lightSeconds = stage(SleepSessionRecord.STAGE_TYPE_LIGHT), remSeconds = stage(SleepSessionRecord.STAGE_TYPE_REM),
                awakeSeconds = awake, hrv = hrv[d], restingHr = beats[d], steps = steps[d], weightKg = weights[d],
            )
        }
    }

    override suspend fun activities(since: Instant): List<HealthActivityDto> {
        val done = read(ExerciseSessionRecord::class, TimeRangeFilter.after(since.toJavaInstant()))
        val metrics = setOfNotNull(
            DistanceRecord.DISTANCE_TOTAL.takeIf { allowed(DistanceRecord::class) },
            HeartRateRecord.BPM_AVG.takeIf { allowed(HeartRateRecord::class) }, HeartRateRecord.BPM_MAX.takeIf { allowed(HeartRateRecord::class) },
        )
        return done.mapNotNull { s ->
            val sport = SPORTS[s.exerciseType] ?: return@mapNotNull null
            if (s.metadata.dataOrigin.packageName == context.packageName || s.metadata.recordingMethod == Metadata.RECORDING_METHOD_MANUAL_ENTRY) return@mapNotNull null
            val sums = if (metrics.isEmpty()) null else client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(s.startTime, s.endTime), setOf(s.metadata.dataOrigin)))
            HealthActivityDto(
                s.metadata.id, sport, s.startTime.toKotlinInstant(), s.startZoneOffset?.totalSeconds, Duration.between(s.startTime, s.endTime).seconds.toInt(),
                sums?.get(DistanceRecord.DISTANCE_TOTAL)?.inMeters, sums?.get(HeartRateRecord.BPM_AVG)?.toInt(), sums?.get(HeartRateRecord.BPM_MAX)?.toInt(), s.title,
                s.metadata.device?.let { d -> listOfNotNull(d.manufacturer, d.model).joinToString(" ").ifEmpty { null } },
            )
        }
    }

    override suspend fun save(run: ActivitySummary) {
        val start = run.startAt.toJavaInstant()
        val end = (run.startAt + (run.elapsedS ?: run.movingS ?: return).seconds).toJavaInstant()
        if (!end.isAfter(start)) return
        val offset = run.utcOffsetS?.let(ZoneOffset::ofTotalSeconds)
        val phone = Device(type = Device.TYPE_PHONE)
        // With our id, so that sending it twice changes it and doesn't add another.
        client.insertRecords(
            listOfNotNull(
                ExerciseSessionRecord(
                    startTime = start, startZoneOffset = offset, endTime = end, endZoneOffset = offset, metadata = Metadata.activelyRecorded(phone, run.id),
                    exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, title = run.name,
                ),
                run.distanceM?.takeIf { it > 0 }?.let {
                    DistanceRecord(startTime = start, startZoneOffset = offset, endTime = end, endZoneOffset = offset, distance = Length.meters(it), metadata = Metadata.activelyRecorded(phone, "${run.id}-m"))
                },
            ),
        )
    }

    private companion object {
        const val MOST = 20_000
        val SPORTS = mapOf(
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING to Sport.RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL to Sport.RUNNING,
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING to Sport.CYCLING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY to Sport.CYCLING,
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL to Sport.SWIMMING, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER to Sport.SWIMMING,
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING to Sport.HIKING, ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING to Sport.STRENGTH,
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING to Sport.STRENGTH,
        )
    }
}

@Composable
actual fun rememberHealthAccess(onResult: (Boolean) -> Unit): () -> Unit {
    val latest by rememberUpdatedState(onResult)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted -> latest(granted.any { it in PERMISSIONS }) }
    return remember(launcher) {
        {
            scope.launch {
                val granted = HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
                if (granted.containsAll(PERMISSIONS)) latest(true) else launcher.launch(PERMISSIONS)
            }
        }
    }
}
