package io.fitplatform.backend.training.advice

import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.plan.AdviceAnswerRequest
import io.fitplatform.contracts.api.plan.CreatePlanBreakRequest
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanBreakDto
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class PlanAdviceController(private val advice: PlanAdviceService) {

    @GetMapping(ApiPaths.PLAN_ADVICE)
    fun get(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "false") reshape: Boolean): PlanAdviceDto = advice.current(jwt.userId(), reshape)

    @PostMapping(ApiPaths.PLAN_ADVICE_ACCEPT)
    fun accept(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "false") reshape: Boolean, @RequestBody req: AdviceAnswerRequest): PlanAdviceDto = advice.accept(jwt.userId(), req.id, reshape)

    @PostMapping(ApiPaths.PLAN_ADVICE_DECLINE)
    fun decline(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "false") reshape: Boolean, @RequestBody req: AdviceAnswerRequest): PlanAdviceDto = advice.decline(jwt.userId(), req.id, reshape)

    @PostMapping(ApiPaths.PLAN_BREAKS)
    @ResponseStatus(HttpStatus.CREATED)
    fun startBreak(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: CreatePlanBreakRequest): PlanBreakDto = advice.startBreak(jwt.userId(), req)

    @DeleteMapping(ApiPaths.PLAN_BREAK)
    fun endBreak(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        advice.endBreak(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }
}
