package io.fitplatform.backend.integration.intervals

import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.integration.ConnectIntervalsRequest
import io.fitplatform.contracts.api.integration.IntervalsDto
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** intervals.icu, which sends planned workouts on to Garmin: [IntervalsService]. */
@RestController
class IntervalsController(private val intervals: IntervalsService) {

    @GetMapping(ApiPaths.INTEGRATION_INTERVALS)
    fun status(@AuthenticationPrincipal jwt: Jwt): IntervalsDto = intervals.status(jwt.userId())

    /** Checks the key with intervals.icu, keeps it, and sends the coming workouts before answering. */
    @PostMapping(ApiPaths.INTERVALS_CONNECT)
    fun connect(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: ConnectIntervalsRequest): IntervalsDto =
        intervals.connect(jwt.userId(), req.apiKey)

    /** Takes the coming workouts off intervals.icu, and forgets the key. */
    @DeleteMapping(ApiPaths.INTEGRATION_INTERVALS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun disconnect(@AuthenticationPrincipal jwt: Jwt) = intervals.disconnect(jwt.userId())
}
