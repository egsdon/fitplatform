package io.fitplatform.backend.gym

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymLogDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.SaveGymSessionRequest
import io.fitplatform.contracts.api.gym.WatchSetsDto
import java.time.Clock
import java.util.UUID
import kotlin.time.toKotlinInstant
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/** What you lifted, written down beside the strength activity your watch recorded. */
@Service
class GymService(private val gym: GymRepository, private val blobs: BlobStore, private val clock: Clock) {
    fun all(userId: UUID) = GymLogDto(gym.all(userId))

    fun watchSets(userId: UUID, activityId: UUID): WatchSetsDto {
        val key = (gym.activity(userId, activityId) ?: throw missing()).fileKey
        return WatchSetsDto(key?.let(blobs::get)?.let(WatchSets::read).orEmpty())
    }

    /** The whole log afterwards. */
    fun save(userId: UUID, activityId: UUID, req: SaveGymSessionRequest): GymLogDto {
        val errors = problems(req)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        gym.activity(userId, activityId) ?: throw missing()
        if (req.exercises.isEmpty()) gym.delete(userId, activityId)
        else gym.save(userId, activityId, req.exercises.map { it.copy(name = it.name.trim()) }, clock.instant().toKotlinInstant())
        return all(userId)
    }

    private fun problems(req: SaveGymSessionRequest): List<FieldError> = buildList {
        if (req.exercises.size > SaveGymSessionRequest.MAX_EXERCISES) add(FieldError("exercises", "TOO_LONG", "Use at most ${SaveGymSessionRequest.MAX_EXERCISES} exercises."))
        req.exercises.forEachIndexed { i, e -> problem(e)?.let { add(FieldError("exercises[$i]", "INVALID", it)) } }
    }

    private fun problem(e: GymExerciseDto): String? = when {
        e.name.trim().length !in 1..SaveGymSessionRequest.MAX_NAME -> "Use a name of 1 to ${SaveGymSessionRequest.MAX_NAME} characters."
        e.sets.size !in 1..SaveGymSessionRequest.MAX_SETS -> "Use 1 to ${SaveGymSessionRequest.MAX_SETS} sets."
        !e.sets.all(::possible) -> "A set needs its repetitions or its seconds."
        else -> null
    }

    private fun possible(s: GymSetDto): Boolean {
        val weight = s.weightKg
        return (s.reps != null || s.seconds != null) &&
            (s.reps ?: 1) in 1..SaveGymSessionRequest.MAX_REPS &&
            (s.seconds ?: 1) in 1..SaveGymSessionRequest.MAX_SECONDS &&
            (weight == null || weight > 0 && weight <= SaveGymSessionRequest.MAX_KG)
    }

    private fun missing() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Strength activity not found")
}

@RestController
class GymController(private val gym: GymService) {
    @GetMapping(ApiPaths.GYM)
    fun all(@AuthenticationPrincipal jwt: Jwt): GymLogDto = gym.all(jwt.userId())

    @GetMapping(ApiPaths.ACTIVITY_WATCH_SETS)
    fun watchSets(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): WatchSetsDto = gym.watchSets(jwt.userId(), id)

    @PutMapping(ApiPaths.ACTIVITY_GYM)
    fun save(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: SaveGymSessionRequest): GymLogDto = gym.save(jwt.userId(), id, req)
}
