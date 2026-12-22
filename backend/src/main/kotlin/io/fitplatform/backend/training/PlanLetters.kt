package io.fitplatform.backend.training

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.journey.LetterDto
import io.fitplatform.contracts.api.journey.NewLetterRequest
import io.fitplatform.contracts.api.journey.PlanLetterDto
import java.util.UUID
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Repository
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Repository
class PlanLetterRepository(private val jdbc: JdbcClient) {
    /** Every letter with its text, by its plan's race day. */
    fun all(userId: UUID): Map<UUID, LetterDto> = jdbc.sql(
        "select l.plan_id, l.text, l.written_at, p.race_date from plan_letter l join training_plan p on p.id = l.plan_id where p.user_id = :u and p.race_date is not null order by l.written_at",
    ).param("u", userId)
        .query { rs, _ ->
            rs.getObject("plan_id", UUID::class.java) to
                LetterDto(rs.instant("written_at"), rs.getObject("race_date", java.time.LocalDate::class.java).toKotlinLocalDate(), rs.getString("text"))
        }.list().filterNotNull().toMap()

    /** False when the plan has one already. */
    fun insert(planId: UUID, text: String, now: Instant): Boolean =
        jdbc.sql("insert into plan_letter (plan_id, text, written_at) values (:p, :t, :now) on conflict do nothing")
            .param("p", planId).param("t", text).param("now", now.toOffsetDateTime()).update() == 1
}

/** A letter to yourself, written before the race and read on its morning. Until then the server keeps its words back. */
@Service
class PlanLetters(private val letters: PlanLetterRepository, private val plans: PlanRepository, private val support: TrainingSupport) {
    fun get(userId: UUID, planId: UUID): PlanLetterDto {
        plan(userId, planId)
        val letter = letters.all(userId)[planId] ?: return PlanLetterDto()
        return PlanLetterDto(if (today(userId) >= letter.opensOn) letter else letter.copy(text = null))
    }

    fun write(userId: UUID, planId: UUID, req: NewLetterRequest): PlanLetterDto {
        val race = plan(userId, planId).raceDate
        val text = req.text.trim()
        if (text.length !in 1..NewLetterRequest.MAX_TEXT) {
            throw ApiException.validation(listOf(FieldError("text", "INVALID", "Write 1 to ${NewLetterRequest.MAX_TEXT} characters.")))
        }
        if (race == null || race <= today(userId)) throw state("A letter is written before race day.")
        if (!letters.insert(planId, text, support.userTime(userId).now)) throw state("This plan has its letter already.")
        return get(userId, planId)
    }

    private fun plan(userId: UUID, id: UUID) = plans.findPlan(userId, id) ?: throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Plan not found")
    private fun today(userId: UUID): LocalDate = support.userTime(userId).let { it.now.toLocalDateTime(it.zone).date }
    private fun state(title: String) = ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, title)
}

@RestController
class PlanLetterController(private val letters: PlanLetters) {
    @GetMapping(ApiPaths.PLAN_LETTER)
    fun get(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): PlanLetterDto = letters.get(jwt.userId(), id)

    @PostMapping(ApiPaths.PLAN_LETTER)
    @ResponseStatus(HttpStatus.CREATED)
    fun write(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: NewLetterRequest): PlanLetterDto = letters.write(jwt.userId(), id, req)
}
