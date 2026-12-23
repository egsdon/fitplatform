package io.fitplatform.backend.progress

import io.fitplatform.backend.activity.ActivityRepository
import io.fitplatform.backend.coach.AthleteSnapshotBuilder
import io.fitplatform.backend.coach.DatedActivity
import io.fitplatform.backend.coach.EffortInput
import io.fitplatform.backend.coach.EnteredResult
import io.fitplatform.backend.coach.RaceDone
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.health.HealthDays
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.integration.garmin.GarminSyncRepository
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.RunningNow
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.monday
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.garminSourced
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.progress.GarminFitnessAgeDto
import io.fitplatform.contracts.api.progress.GarminPredictionDto
import io.fitplatform.contracts.api.progress.GarminPredictionsDto
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.SetGarminPredictionRequest
import java.util.UUID
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@Service
class ProgressService(
    private val support: TrainingSupport,
    private val activities: ActivityRepository,
    private val plans: PlanRepository,
    private val garminSync: GarminSyncRepository,
    private val garminPredictions: GarminPredictionRepository,
    private val garminHealth: GarminHealthRepository,
    private val health: HealthDays,
    private val runningNow: RunningNow,
) {
    @Transactional
    fun progress(userId: UUID, weeks: Int): ProgressDto {
        if (weeks !in ProgressDto.RANGES) {
            throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "Unsupported range", "weeks must be one of ${ProgressDto.RANGES.joinToString()}.")
        }
        val time = support.userTime(userId)
        val today = time.today
        val zone = time.zone
        val first = monday(today).minus(7 * (weeks - 1), DateTimeUnit.DAY)

        val dated = support.activitiesByDay(userId, zone, first.minus(ProgressBuilder.LOAD_WARM_UP_DAYS, DateTimeUnit.DAY), today)
            .flatMap { (date, list) -> list.map { DatedActivity(date, it) } }
            .sortedBy { it.activity.summary.startAt }

        // A day either side, as for activities by day; the builder keeps the days it counts.
        val effortsFrom = first.minus(AthleteSnapshotBuilder.EFFORT_DAYS + 1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        val efforts = activities.bestEffortsBetween(userId, effortsFrom, today.plus(2, DateTimeUnit.DAY).atStartOfDayIn(zone)).map {
            EffortInput(it.type, it.elapsedS, it.activityId, it.runStartAt.toLocalDateTime(zone).date)
        }
        val workouts = plans.workoutsBetween(userId, first.minus(AthleteSnapshotBuilder.EFFORT_DAYS, DateTimeUnit.DAY), today)
        val races = AthleteSnapshotBuilder.racesDone(workouts).mapNotNull { w ->
            activities.findTimed(userId, UUID.fromString(w.completedActivityId))?.let { RaceDone(w.scheduledOn, it) }
        }
        val entered = plans.listPlans(userId).mapNotNull { plan ->
            plan.inputs.recentResult?.let { EnteredResult(plan.createdAt.toLocalDateTime(zone).date, it.distanceMeters, it.durationSeconds) }
        }
        val records = activities.personalRecords(userId)
        val vo2max = garminSync.vo2max(userId, first.minus(AthleteSnapshotBuilder.EFFORT_DAYS, DateTimeUnit.DAY).toJavaLocalDate(), today.toJavaLocalDate())
        val predicted = garminPredictions.all(userId)
        val fitness = garminHealth.fitness(userId)
        val fitnessAge = fitness?.fitnessAge?.let { GarminFitnessAgeDto(it, fitness.age) }
        val days = health.days(userId, first.toJavaLocalDate(), today.toJavaLocalDate())
        val recovery = RecoveryBuilder.build(
            today, first, days,
            health.newestWeight(userId)?.let { it.day.toKotlinLocalDate() to it.kg },
            fitness?.weekStartsOn,
        )
        val garmin = recovery != null && garminHealth.any(userId) || fitnessAge != null || vo2max.isNotEmpty() || predicted.isNotEmpty() || dated.any { it.activity.summary.garminSourced } || races.any { it.activity.summary.garminSourced } ||
            activities.anyGarminSourced(userId, efforts.map { it.activityId } + records.map { it.activityId })
        return ProgressBuilder.build(ProgressInput(today, weeks, dated, efforts, races, entered, records, vo2max, predicted)).copy(garminSourced = garmin, recovery = recovery, garminFitnessAge = fitnessAge, easyPace = runningNow.easyPace(userId, time))
    }

    /** Keeps Garmin's predicted time for one distance, as the user copied it from the watch, or takes it away. */
    @Transactional
    fun setGarminPrediction(userId: UUID, req: SetGarminPredictionRequest): GarminPredictionsDto {
        val km = req.distanceMeters / 1000
        val seconds = req.seconds
        val problem = when {
            req.distanceMeters !in ProgressDto.PREDICTED -> "distanceMeters must be one of ${ProgressDto.PREDICTED.joinToString()}."
            seconds != null && seconds / km !in POSSIBLE_PACE -> "seconds must be between 2 and 30 minutes a kilometer."
            else -> null
        }
        if (problem != null) throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "Not a predicted race time", problem)
        if (seconds == null) garminPredictions.delete(userId, req.distanceMeters)
        else garminPredictions.save(userId, GarminPredictionDto(req.distanceMeters, seconds, support.userTime(userId).today))
        return GarminPredictionsDto(garminPredictions.all(userId))
    }

    private companion object {
        /** Seconds per km: no one runs 5 km faster than the one, or calls the other a race. */
        val POSSIBLE_PACE = 120.0..1800.0
    }
}

@RestController
class ProgressController(private val progress: ProgressService) {
    /** Your progress over 12, 26 or 52 weeks: weekly running, consistency, load, VO2max, predictions and records. */
    @GetMapping(ApiPaths.PROGRESS)
    fun progress(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "12") weeks: Int): ProgressDto =
        progress.progress(jwt.userId(), weeks)

    @PutMapping(ApiPaths.PROGRESS_GARMIN_PREDICTIONS)
    fun setGarminPrediction(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: SetGarminPredictionRequest): GarminPredictionsDto =
        progress.setGarminPrediction(jwt.userId(), req)
}
