package io.fitplatform.backend.integration.intervals

import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.integration.ConnectIntervalsRequest
import io.fitplatform.contracts.api.integration.IntervalsDto
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** intervals.icu, which sends planned workouts on to Garmin: [IntervalsService]. */
@RestController
class IntervalsController(private val intervals: IntervalsService) {

    @GetMapping(ApiPaths.INTEGRATION_INTERVALS)
    fun status(@AuthenticationPrincipal jwt: Jwt): IntervalsDto = intervals.status(jwt.userId())

    /** Checks the key with intervals.icu and keeps it. Nothing is sent yet. */
    @PostMapping(ApiPaths.INTERVALS_CONNECT)
    fun connect(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: ConnectIntervalsRequest): IntervalsDto =
        intervals.connect(jwt.userId(), req.apiKey)

    /** Asks intervals.icu now whether it passes workouts on to Garmin. */
    @PostMapping(ApiPaths.INTERVALS_CHECK)
    fun check(@AuthenticationPrincipal jwt: Jwt): IntervalsDto = intervals.check(jwt.userId())

    /** Sends a plan's coming workouts before answering, and later what changes in it. */
    @PutMapping(ApiPaths.INTERVALS_PLAN)
    fun sendPlan(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): IntervalsDto = intervals.choosePlan(jwt.userId(), id, send = true)

    @DeleteMapping(ApiPaths.INTERVALS_PLAN)
    fun takeOffPlan(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): IntervalsDto = intervals.choosePlan(jwt.userId(), id, send = false)

    @PutMapping(ApiPaths.INTERVALS_WORKOUT)
    fun sendWorkout(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): IntervalsDto = intervals.chooseWorkout(jwt.userId(), id, send = true)

    @DeleteMapping(ApiPaths.INTERVALS_WORKOUT)
    fun takeOffWorkout(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): IntervalsDto = intervals.chooseWorkout(jwt.userId(), id, send = false)

    /** Takes the coming workouts off intervals.icu, and forgets the key. */
    @DeleteMapping(ApiPaths.INTEGRATION_INTERVALS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun disconnect(@AuthenticationPrincipal jwt: Jwt) = intervals.disconnect(jwt.userId())
}
