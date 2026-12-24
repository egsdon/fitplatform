package io.fitplatform.backend.training

import io.fitplatform.backend.common.parseIfMatch
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.training.fit.WorkoutFitFile
import io.fitplatform.backend.training.matching.WorkoutMatchingService
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.plan.CalendarDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanListDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.SetFeelingRequest
import io.fitplatform.contracts.api.plan.SetPlanStrengthRequest
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import jakarta.servlet.http.HttpServletResponse
import java.util.UUID
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class PlanController(private val plans: PlanService, private val runningNow: RunningNow) {

    @PostMapping(ApiPaths.PLAN_DRAFTS)
    @ResponseStatus(HttpStatus.CREATED)
    fun createDraft(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: CreatePlanDraftRequest): PlanDto =
        plans.createDraft(jwt.userId(), req)

    @GetMapping(ApiPaths.PLANS)
    fun list(@AuthenticationPrincipal jwt: Jwt): PlanListDto = plans.list(jwt.userId())

    @GetMapping(ApiPaths.RUNNING_ZONES)
    fun runningZones(@AuthenticationPrincipal jwt: Jwt): RunningZonesDto = runningNow.zones(jwt.userId())

    @GetMapping(ApiPaths.PLAN_LENGTH)
    fun length(@AuthenticationPrincipal jwt: Jwt, @RequestParam goal: TrainingGoal, @RequestParam(required = false) targetTimeSeconds: Int?): PlanLengthDto =
        plans.length(jwt.userId(), goal, targetTimeSeconds)

    @GetMapping(ApiPaths.PLAN)
    fun get(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PlanDto = plans.get(jwt.userId(), id)

    @PostMapping(ApiPaths.PLAN_APPROVE)
    fun approve(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PlanDto = plans.approve(jwt.userId(), id)

    @PostMapping(ApiPaths.PLAN_PAUSE)
    fun pause(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PlanDto = plans.pause(jwt.userId(), id)

    @PutMapping(ApiPaths.PLAN_STRENGTH)
    fun setStrength(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: SetPlanStrengthRequest): PlanDto =
        plans.setStrength(jwt.userId(), id, req.perWeek)

    @PostMapping(ApiPaths.PLAN_RESUME)
    fun resume(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PlanDto = plans.resume(jwt.userId(), id)

    @PostMapping(ApiPaths.PLAN_RESHAPE)
    fun reshape(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: ReshapePlanRequest): PlanDto = plans.reshape(jwt.userId(), id, req)

    @DeleteMapping(ApiPaths.PLAN)
    fun delete(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        plans.delete(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping(ApiPaths.PAST_PLAN)
    fun deletePast(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        plans.deletePast(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }
}

@RestController
class CalendarController(private val calendar: CalendarService) {

    @GetMapping(ApiPaths.CALENDAR)
    fun get(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): CalendarDto = calendar.calendar(jwt.userId(), from, to)
}

@RestController
class ScheduledWorkoutController(
    private val workouts: ScheduledWorkoutService,
    private val matching: WorkoutMatchingService,
) {

    @PostMapping(ApiPaths.SCHEDULED_WORKOUTS)
    @ResponseStatus(HttpStatus.CREATED) // for the OpenAPI document; the ResponseEntity sets it
    fun create(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: CreateScheduledWorkoutRequest): ResponseEntity<ScheduledWorkoutDto> =
        workouts.create(jwt.userId(), req).withETag(HttpStatus.CREATED)

    @GetMapping(ApiPaths.SCHEDULED_WORKOUT)
    fun get(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<ScheduledWorkoutDto> =
        workouts.get(jwt.userId(), id).withETag()

    @PatchMapping(ApiPaths.SCHEDULED_WORKOUT)
    fun update(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: UUID,
        @RequestHeader(ApiPaths.HEADER_IF_MATCH, required = false) ifMatch: String?,
        @RequestBody req: UpdateScheduledWorkoutRequest,
    ): ResponseEntity<ScheduledWorkoutDto> =
        workouts.update(jwt.userId(), id, parseIfMatch(ifMatch, "workout"), req).withETag()

    @PostMapping(ApiPaths.SCHEDULED_WORKOUT_SKIP)
    fun skip(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<ScheduledWorkoutDto> =
        workouts.skip(jwt.userId(), id).withETag()

    @PostMapping(ApiPaths.SCHEDULED_WORKOUT_UNSKIP)
    fun unskip(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<ScheduledWorkoutDto> =
        workouts.unskip(jwt.userId(), id).withETag()

    @PutMapping(ApiPaths.SCHEDULED_WORKOUT_FEELING)
    fun setFeeling(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: SetFeelingRequest): ResponseEntity<ScheduledWorkoutDto> =
        workouts.setFeeling(jwt.userId(), id, req.feeling).withETag()

    @PostMapping(ApiPaths.SCHEDULED_WORKOUT_MATCH)
    fun match(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: MatchActivityRequest): ResponseEntity<ScheduledWorkoutDto> =
        matching.match(jwt.userId(), id, req).withETag()

    @PostMapping(ApiPaths.SCHEDULED_WORKOUT_UNMATCH)
    fun unmatch(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<ScheduledWorkoutDto> =
        matching.unmatch(jwt.userId(), id).withETag()

    @PostMapping(ApiPaths.SCHEDULED_WORKOUT_DECLINE)
    fun decline(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: MatchActivityRequest): ResponseEntity<ScheduledWorkoutDto> =
        matching.decline(jwt.userId(), id, req).withETag()

    @GetMapping(ApiPaths.SCHEDULED_WORKOUT_COMPARISON)
    fun comparison(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): WorkoutComparisonDto =
        matching.comparison(jwt.userId(), id)

    /** The workout as a FIT file, for a Garmin watch or bike computer. */
    @GetMapping(ApiPaths.SCHEDULED_WORKOUT_FIT)
    fun fitFile(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, response: HttpServletResponse) {
        val file = workouts.watchFile(jwt.userId(), id)
        response.contentType = WorkoutFitFile.MEDIA_TYPE
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"${file.name}\"")
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store")
        response.outputStream.write(file.bytes)
    }

    @DeleteMapping(ApiPaths.SCHEDULED_WORKOUT)
    fun delete(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        workouts.delete(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }

    private fun ScheduledWorkoutDto.withETag(status: HttpStatus = HttpStatus.OK) =
        ResponseEntity.status(status).eTag("\"$version\"").body(this)
}
