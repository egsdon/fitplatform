package io.fitplatform.backend.training

import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.PlanSummaryDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.VolumeDto
import io.fitplatform.contracts.api.profile.ProfileDto
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import java.time.Clock
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/** The user's time zone and "now", the activities on their local days, and planned and actual volume. */
@Component
class TrainingSupport(
    private val profiles: ProfileRepository,
    private val activities: ActivityRepository,
    private val clock: Clock,
) {
    class UserTime(val profile: ProfileDto, val zone: TimeZone, val now: Instant) {
        val today: LocalDate get() = now.toLocalDateTime(zone).date
    }

    fun userTime(userId: UUID): UserTime {
        val profile = profiles.find(userId) ?: throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Profile not found")
        val zone = runCatching { TimeZone.of(profile.timezone) }.getOrDefault(TimeZone.UTC)
        return UserTime(profile, zone, clock.instant().toKotlinInstant())
    }

    /** Activities on the user's local days [[from], [to]], by day. A day is the activity's own local date. */
    fun activitiesByDay(userId: UUID, zone: TimeZone, from: LocalDate, to: LocalDate): Map<LocalDate, List<TimedActivity>> {
        // A day either side: an activity's own offset can put it on another local day than the user's zone does.
        val start = from.minus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        val end = to.plus(2, DateTimeUnit.DAY).atStartOfDayIn(zone)
        return activities.startedBetween(userId, start, end)
            .groupBy { localDate(it, zone) }
            .filterKeys { it in from..to }
    }

    fun localDate(activity: TimedActivity, zone: TimeZone): LocalDate {
        val s = activity.summary
        return s.utcOffsetS?.let { (s.startAt + it.seconds).toLocalDateTime(TimeZone.UTC).date }
            ?: s.startAt.toLocalDateTime(zone).date
    }
}

fun monday(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

/** The running and other endurance planned in these workouts now: strength and skipped ones do not count. Values are estimates. */
fun plannedVolume(workouts: List<ScheduledWorkoutDto>): VolumeDto {
    val counted = workouts.filter { it.status != ScheduledWorkoutStatus.SKIPPED && it.definition.sport != Sport.STRENGTH }
    return VolumeDto(
        seconds = counted.sumOf { it.estimate.durationSeconds ?: 0 },
        meters = counted.sumOf { it.estimate.distanceMeters ?: 0 },
        complete = counted.all { it.estimate.durationSeconds != null && it.estimate.distanceMeters != null },
    )
}

/** What was run: running activities' timer time (elapsed time when the file has none) and distance, as measured. */
fun actualVolume(activities: List<TimedActivity>): VolumeDto {
    val runs = activities.filter { it.summary.sport == Sport.RUNNING }
    return VolumeDto(
        seconds = runs.sumOf { it.timerS ?: it.summary.elapsedS ?: 0.0 }.roundToInt(),
        meters = runs.sumOf { it.summary.distanceM ?: 0.0 }.roundToInt(),
        complete = runs.all { (it.timerS ?: it.summary.elapsedS) != null && it.summary.distanceM != null },
    )
}

/**
 * The status a plan has today. A plan past its last day is completed, even before a write has recorded it (see
 * [PlanRepository.completeEnded]); a paused general-fitness plan is not, since resuming moves its end.
 */
fun effectiveStatus(plan: PlanRow, today: LocalDate): PlanStatus = when {
    plan.endDate >= today -> plan.status
    plan.status == PlanStatus.ACTIVE -> PlanStatus.COMPLETED
    plan.status == PlanStatus.PAUSED && plan.goal != TrainingGoal.GENERAL_FITNESS -> PlanStatus.COMPLETED
    else -> plan.status
}

fun PlanRow.summaryOn(today: LocalDate): PlanSummaryDto = summary().copy(status = effectiveStatus(this, today))

fun notFound(what: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "$what not found")

fun invalidState(title: String, detail: String) = ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, title, detail)
