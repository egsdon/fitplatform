package io.fitplatform.shared.health

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.domain.ActivitySummary
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.offsetAt
import kotlinx.datetime.plus
import kotlinx.datetime.toKotlinInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.toNSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.HealthKit.HKCategorySample
import platform.HealthKit.HKCategoryTypeIdentifierSleepAnalysis
import platform.HealthKit.HKHealthStore
import platform.HealthKit.HKMetadataKeyWasUserEntered
import platform.HealthKit.HKObjectQueryNoLimit
import platform.HealthKit.HKObjectType
import platform.HealthKit.HKQuantity
import platform.HealthKit.HKQuantitySample
import platform.HealthKit.HKQuantityType
import platform.HealthKit.HKQuantityTypeIdentifierBodyMass
import platform.HealthKit.HKQuantityTypeIdentifierDistanceWalkingRunning
import platform.HealthKit.HKQuantityTypeIdentifierHeartRate
import platform.HealthKit.HKQuantityTypeIdentifierHeartRateVariabilitySDNN
import platform.HealthKit.HKQuantityTypeIdentifierRestingHeartRate
import platform.HealthKit.HKQuantityTypeIdentifierStepCount
import platform.HealthKit.HKQuery
import platform.HealthKit.HKQueryOptionNone
import platform.HealthKit.HKSample
import platform.HealthKit.HKSampleQuery
import platform.HealthKit.HKSampleType
import platform.HealthKit.HKSource
import platform.HealthKit.HKStatisticsCollectionQuery
import platform.HealthKit.HKStatisticsOptionCumulativeSum
import platform.HealthKit.HKUnit
import platform.HealthKit.HKWorkout
import platform.HealthKit.HKWorkoutActivityType
import platform.HealthKit.HKWorkoutActivityTypeCycling
import platform.HealthKit.HKWorkoutActivityTypeFunctionalStrengthTraining
import platform.HealthKit.HKWorkoutActivityTypeHiking
import platform.HealthKit.HKWorkoutActivityTypeRunning
import platform.HealthKit.HKWorkoutActivityTypeSwimming
import platform.HealthKit.HKWorkoutActivityTypeTraditionalStrengthTraining
import platform.HealthKit.HKWorkoutBuilder
import platform.HealthKit.HKWorkoutConfiguration
import platform.HealthKit.countUnit
import platform.HealthKit.meterUnit
import platform.HealthKit.predicateForSamplesWithStartDate

private val health by lazy { HKHealthStore() }

private fun quantity(id: String?): HKQuantityType = HKObjectType.quantityTypeForIdentifier(id)!!
private val SLEEP get() = HKObjectType.categoryTypeForIdentifier(HKCategoryTypeIdentifierSleepAnalysis)!!
private val DISTANCE get() = quantity(HKQuantityTypeIdentifierDistanceWalkingRunning)
private val HEART get() = quantity(HKQuantityTypeIdentifierHeartRate)
private val BEATS get() = HKUnit.unitFromString("count/min")

/** Apple Health. iOS never says what may be read: what isn't allowed just looks empty. */
class IosHealth : HealthStore {
    override val apple = true
    override val available: Boolean get() = HKHealthStore.isHealthDataAvailable()

    private suspend fun samples(type: HKSampleType, from: Instant): List<HKSample> = suspendCancellableCoroutine { done ->
        val query = HKSampleQuery(type, HKQuery.predicateForSamplesWithStartDate(from.toNSDate(), endDate = null, options = HKQueryOptionNone), HKObjectQueryNoLimit, null) { _, found, _ ->
            if (done.isActive) done.resume(found.orEmpty().filterIsInstance<HKSample>())
        }
        done.invokeOnCancellation { health.stopQuery(query) }
        health.executeQuery(query)
    }

    private suspend fun values(id: String?, unit: HKUnit, from: Instant, zone: TimeZone): Map<LocalDate, List<Double>> =
        samples(quantity(id), from).filterIsInstance<HKQuantitySample>().sortedBy { it.endDate.toKotlinInstant() }
            .groupBy({ it.endDate.toKotlinInstant().toLocalDateTime(zone).date }) { it.quantity.doubleValueForUnit(unit) }

    /** Added up by Apple Health, which knows when phone and watch counted the same steps. */
    @OptIn(ExperimentalForeignApi::class)
    private suspend fun steps(from: Instant, to: Instant, zone: TimeZone): Map<LocalDate, Int> = suspendCancellableCoroutine { done ->
        val query = HKStatisticsCollectionQuery(
            quantity(HKQuantityTypeIdentifierStepCount), HKQuery.predicateForSamplesWithStartDate(from.toNSDate(), endDate = to.toNSDate(), options = HKQueryOptionNone),
            HKStatisticsOptionCumulativeSum, from.toNSDate(), NSDateComponents().apply { day = 1 },
        )
        query.initialResultsHandler = { _, found, _ ->
            val days = mutableMapOf<LocalDate, Int>()
            found?.enumerateStatisticsFromDate(from.toNSDate(), toDate = to.toNSDate()) { s, _ ->
                val n = s?.sumQuantity()?.doubleValueForUnit(HKUnit.countUnit())?.toInt() ?: 0
                if (s != null && n > 0) days[s.startDate.toKotlinInstant().toLocalDateTime(zone).date] = n
            }
            if (done.isActive) done.resume(days)
        }
        done.invokeOnCancellation { health.stopQuery(query) }
        health.executeQuery(query)
    }

    override suspend fun days(from: LocalDate, to: LocalDate, zone: TimeZone): List<HealthDayDto> {
        val start = from.atStartOfDayIn(zone)
        // A stretch before midnight belongs to the morning after. Two apps may each have the night: the longer one.
        val nights = samples(SLEEP, start).filterIsInstance<HKCategorySample>()
            .groupBy { (it.endDate.toKotlinInstant() + EVENING).toLocalDateTime(zone).date }
            .mapValues { (_, all) -> all.groupBy { it.sourceRevision.source.bundleIdentifier }.values.maxBy { night -> night.filter { it.value in ASLEEP }.sumOf { it.lasted() } } }
        val beats = values(HKQuantityTypeIdentifierRestingHeartRate, BEATS, start, zone)
        val hrv = values(HKQuantityTypeIdentifierHeartRateVariabilitySDNN, HKUnit.unitFromString("ms"), start, zone)
        val weights = values(HKQuantityTypeIdentifierBodyMass, HKUnit.unitFromString("kg"), start, zone)
        val steps = steps(start, to.plus(DatePeriod(days = 1)).atStartOfDayIn(zone), zone)
        return (nights.keys + beats.keys + hrv.keys + weights.keys + steps.keys).filter { it in from..to }.sorted().map { d ->
            fun stage(kinds: Set<Long>) = nights[d]?.filter { it.value in kinds }?.sumOf { it.lasted() }?.roundToInt()?.takeIf { it > 0 }
            HealthDayDto(
                d, sleepSeconds = stage(ASLEEP), deepSeconds = stage(setOf(DEEP)), lightSeconds = stage(setOf(CORE)), remSeconds = stage(setOf(REM)), awakeSeconds = stage(setOf(AWAKE)),
                hrv = hrv[d]?.average()?.roundToInt(), restingHr = beats[d]?.last()?.roundToInt(), steps = steps[d], weightKg = weights[d]?.last(),
            )
        }
    }

    private fun HKSample.lasted(): Double = (endDate.toKotlinInstant() - startDate.toKotlinInstant()).inWholeSeconds.toDouble()

    override suspend fun activities(since: Instant): List<HealthActivityDto> {
        val own = HKSource.defaultSource().bundleIdentifier
        return samples(HKObjectType.workoutType(), since).filterIsInstance<HKWorkout>().mapNotNull { w ->
            val sport = sport(w.workoutActivityType) ?: return@mapNotNull null
            if (w.sourceRevision.source.bundleIdentifier == own || (w.metadata?.get(HKMetadataKeyWasUserEntered) as? NSNumber)?.boolValue == true || w.metadata?.get(HKMetadataKeyWasUserEntered) == true) return@mapNotNull null
            val heart = w.statisticsForType(HEART)
            HealthActivityDto(
                w.UUID.UUIDString, sport, w.startDate.toKotlinInstant(), TimeZone.currentSystemDefault().offsetAt(w.startDate.toKotlinInstant()).totalSeconds, w.duration.roundToInt(),
                w.totalDistance?.doubleValueForUnit(HKUnit.meterUnit()), heart?.averageQuantity()?.doubleValueForUnit(BEATS)?.roundToInt(), heart?.maximumQuantity()?.doubleValueForUnit(BEATS)?.roundToInt(),
                name = null, device = w.device?.name ?: w.sourceRevision.source.name,
            )
        }
    }

    override suspend fun save(run: ActivitySummary) {
        val length = (run.elapsedS ?: run.movingS)?.takeIf { it > 0 } ?: return
        val start = run.startAt.toNSDate()
        val end = (run.startAt + length.seconds).toNSDate()
        val builder = HKWorkoutBuilder(health, HKWorkoutConfiguration().apply { activityType = HKWorkoutActivityTypeRunning }, null)
        finished { builder.beginCollectionWithStartDate(start, it) }
        run.distanceM?.takeIf { it > 0 }?.let { m ->
            finished { builder.addSamples(listOf(HKQuantitySample.quantitySampleWithType(DISTANCE, HKQuantity.quantityWithUnit(HKUnit.meterUnit(), m), start, end)), it) }
        }
        finished { builder.endCollectionWithEndDate(end, it) }
        finished { done -> builder.finishWorkoutWithCompletion { workout, error -> done(workout != null, error) } }
    }

    private suspend fun finished(step: ((Boolean, NSError?) -> Unit) -> Unit) {
        val error = suspendCancellableCoroutine { done -> step { ok, e -> if (done.isActive) done.resume(if (ok) null else e?.localizedDescription ?: "Apple Health said no") } }
        check(error == null) { error.orEmpty() }
    }

    private fun sport(type: HKWorkoutActivityType): Sport? = when (type) {
        HKWorkoutActivityTypeRunning -> Sport.RUNNING
        HKWorkoutActivityTypeCycling -> Sport.CYCLING
        HKWorkoutActivityTypeSwimming -> Sport.SWIMMING
        HKWorkoutActivityTypeHiking -> Sport.HIKING
        HKWorkoutActivityTypeTraditionalStrengthTraining, HKWorkoutActivityTypeFunctionalStrengthTraining -> Sport.STRENGTH
        else -> null
    }

    private companion object {
        val EVENING = 6.hours

        // HKCategoryValueSleepAnalysis: 0 in bed, 1 asleep, 2 awake, 3 core, 4 deep, 5 REM.
        const val AWAKE = 2L
        const val CORE = 3L
        const val DEEP = 4L
        const val REM = 5L
        val ASLEEP = setOf(1L, CORE, DEEP, REM)
    }
}

@Composable
actual fun rememberHealthAccess(onResult: (Boolean) -> Unit): () -> Unit {
    val latest by rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    return remember(scope) { { scope.launch { latest(ask()) } } }
}

/** False when iOS can't ask at all: the app was signed without the right to. */
private suspend fun ask(): Boolean = suspendCancellableCoroutine { done ->
    val share = setOf(HKObjectType.workoutType(), DISTANCE)
    val read = setOf(
        HKObjectType.workoutType(), SLEEP, DISTANCE, HEART, quantity(HKQuantityTypeIdentifierRestingHeartRate), quantity(HKQuantityTypeIdentifierHeartRateVariabilitySDNN),
        quantity(HKQuantityTypeIdentifierStepCount), quantity(HKQuantityTypeIdentifierBodyMass),
    )
    health.requestAuthorizationToShareTypes(share, read) { asked, _ -> if (done.isActive) done.resume(asked) }
}
