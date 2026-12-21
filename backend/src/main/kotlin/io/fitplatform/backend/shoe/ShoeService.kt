package io.fitplatform.backend.shoe

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.NewShoeRequest
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.activity.ShoesDto
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import java.util.UUID
import kotlinx.datetime.atStartOfDayIn
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/** Running shoes: what each has run, and which one new runs get. */
@Service
class ShoeService(private val shoes: ShoeRepository, private val support: TrainingSupport) {
    fun all(userId: UUID) = ShoesDto(shoes.all(userId))

    @Transactional
    fun add(userId: UUID, req: NewShoeRequest): ShoeDto {
        val errors = buildList {
            nameProblem(req.name)?.let(::add)
            distanceProblem(req.startDistanceM)?.let(::add)
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        if (shoes.count(userId) >= MAX_SHOES) {
            throw ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, "Too many shoes", "Delete one first: $MAX_SHOES at most.")
        }
        val time = support.userTime(userId)
        val id = UUID.randomUUID()
        shoes.insert(userId, id, req.name.trim(), req.startDistanceM, time.today, time.today.atStartOfDayIn(time.zone), time.now)
        return shoes.find(userId, id)!!
    }

    @Transactional
    fun change(userId: UUID, id: UUID, req: ShoeChangeRequest): ShoeDto {
        val shoe = shoes.find(userId, id) ?: throw notFound()
        val errors = buildList {
            req.name?.let(::nameProblem)?.let(::add)
            req.startDistanceM?.let(::distanceProblem)?.let(::add)
            if (req.isDefault == false) add(FieldError("isDefault", "INVALID", "Make another shoe the default instead."))
            if (req.isDefault == true && (req.retired ?: shoe.retired)) add(FieldError("isDefault", "INVALID", "A retired shoe can't be the default."))
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        shoes.update(userId, id, req.name?.trim(), req.startDistanceM, req.isDefault == true, req.retired, support.userTime(userId).now)
        return shoes.find(userId, id)!!
    }

    fun delete(userId: UUID, id: UUID) {
        if (!shoes.delete(userId, id)) throw notFound()
    }

    @Transactional
    fun setOnActivity(userId: UUID, activityId: UUID, req: ActivityShoeDto): ActivityShoeDto {
        val shoeId = req.shoeId?.let { runCatching { UUID.fromString(it) }.getOrNull() ?: throw notFound() }
        if (shoeId != null && shoes.find(userId, shoeId) == null) throw notFound()
        if (!shoes.setOnActivity(userId, activityId, shoeId)) {
            throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Activity not found")
        }
        return shoes.ofActivity(activityId) ?: ActivityShoeDto()
    }

    private fun nameProblem(name: String) =
        if (name.trim().length !in 1..MAX_NAME) FieldError("name", "INVALID", "Use 1 to $MAX_NAME characters.") else null

    private fun distanceProblem(m: Double) =
        if (m.isNaN() || m !in 0.0..MAX_START_M) FieldError("startDistanceM", "OUT_OF_RANGE", "Use 0 to ${(MAX_START_M / 1000).toInt()} km.") else null

    private fun notFound() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Shoe not found")

    private companion object {
        const val MAX_NAME = 60
        const val MAX_SHOES = 50
        const val MAX_START_M = 10_000_000.0
    }
}

@RestController
class ShoeController(private val shoes: ShoeService) {
    @GetMapping(ApiPaths.ME_SHOES)
    fun all(@AuthenticationPrincipal jwt: Jwt): ShoesDto = shoes.all(jwt.userId())

    /** The first shoe becomes the default: new runs get it. */
    @PostMapping(ApiPaths.ME_SHOES)
    @ResponseStatus(HttpStatus.CREATED)
    fun add(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: NewShoeRequest): ShoeDto = shoes.add(jwt.userId(), req)

    @PatchMapping(ApiPaths.ME_SHOE)
    fun change(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: ShoeChangeRequest): ShoeDto =
        shoes.change(jwt.userId(), id, req)

    /** Its runs stay, without a shoe. */
    @DeleteMapping(ApiPaths.ME_SHOE)
    fun delete(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        shoes.delete(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }

    @PutMapping(ApiPaths.ACTIVITY_SHOE)
    fun setOnActivity(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: ActivityShoeDto): ActivityShoeDto =
        shoes.setOnActivity(jwt.userId(), id, req)
}
