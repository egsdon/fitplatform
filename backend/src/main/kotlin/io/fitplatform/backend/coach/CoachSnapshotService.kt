package io.fitplatform.backend.coach

import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.effectiveStatus
import io.fitplatform.backend.training.summaryOn
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.plan.PlanStatus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/** Reads what the athlete snapshot is built from, for [AthleteSnapshotBuilder]. */
@Service
class CoachSnapshotService(
    private val support: TrainingSupport,
    private val activities: ActivityRepository,
    private val plans: PlanRepository,
) {
    @Transactional(readOnly = true)
    fun snapshot(userId: UUID): AthleteSnapshotDto {
        val time = support.userTime(userId)
        val today = time.today
        val zone = time.zone

        val dated = support.activitiesByDay(userId, zone, today.minus(AthleteSnapshotBuilder.LOAD_DAYS - 1, DateTimeUnit.DAY), today)
            .flatMap { (date, list) -> list.map { DatedActivity(date, it) } }
            .sortedBy { it.activity.summary.startAt }

        // A day either side, as for activities by day; the builder keeps the days it counts.
        val effortsFrom = today.minus(AthleteSnapshotBuilder.EFFORT_DAYS + 1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        val effortsTo = today.plus(2, DateTimeUnit.DAY).atStartOfDayIn(zone)
        val efforts = activities.bestEffortsBetween(userId, effortsFrom, effortsTo).map {
            EffortInput(it.type, it.elapsedS, it.activityId, it.runStartAt.toLocalDateTime(zone).date)
        }

        val workouts = plans.workoutsBetween(userId, today.minus(365, DateTimeUnit.DAY), today.minus(1, DateTimeUnit.DAY))
        val races = AthleteSnapshotBuilder.racesDone(workouts).mapNotNull { w ->
            activities.findTimed(userId, UUID.fromString(w.completedActivityId))?.let { RaceDone(w.scheduledOn, it) }
        }

        val all = plans.listPlans(userId)
        val entered = all.sortedByDescending { it.createdAt }.mapNotNull { plan ->
            plan.inputs.recentResult?.let { EnteredResult(plan.createdAt.toLocalDateTime(zone).date, it.distanceMeters, it.durationSeconds) }
        }
        val plan = plans.currentPlan(userId)
            ?.takeIf { effectiveStatus(it, today) == PlanStatus.ACTIVE || effectiveStatus(it, today) == PlanStatus.PAUSED }
            ?.summaryOn(today)

        return AthleteSnapshotBuilder.build(
            SnapshotInput(
                today = today,
                now = time.now,
                zone = zone,
                profile = time.profile,
                activities = dated,
                efforts = efforts,
                records = activities.personalRecords(userId),
                workouts = workouts,
                races = races,
                entered = entered,
                plan = plan,
            ),
        )
    }
}

@RestController
class CoachController(private val snapshots: CoachSnapshotService) {
    @GetMapping(ApiPaths.COACH_SNAPSHOT)
    fun snapshot(@AuthenticationPrincipal jwt: Jwt): AthleteSnapshotDto = snapshots.snapshot(jwt.userId())
}
