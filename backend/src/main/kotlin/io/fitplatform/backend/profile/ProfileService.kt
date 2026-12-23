package io.fitplatform.backend.profile

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.safety.Decent
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.contracts.validation.Validation
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID
import kotlin.time.toKotlinInstant

@Service
class ProfileService(private val profiles: ProfileRepository, private val clock: Clock) {

    @Transactional(readOnly = true)
    fun get(userId: UUID): ProfileDto = profiles.find(userId) ?: throw notFound()

    @Transactional
    fun update(userId: UUID, expectedVersion: Long, req: UpdateProfileRequest): ProfileDto {
        val now = clock.instant().toKotlinInstant()
        // "Today" for birth-date checks is the user's local date, not the server's.
        val zone = runCatching { TimeZone.of(req.timezone) }.getOrDefault(TimeZone.UTC)
        val errors = Validation.profile(req, today = now.toLocalDateTime(zone).date)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)

        val current = profiles.find(userId, forUpdate = true) ?: throw notFound()
        if (current.version != expectedVersion) throw conflict(current.version)
        if (req.displayName != current.displayName) Decent.check(req.displayName, "displayName")

        val ok = profiles.update(
            userId,
            expectedVersion,
            req,
            maxHrSource = source(current.maxHr, current.maxHrSource, req.maxHr),
            restingHrSource = source(current.restingHr, current.restingHrSource, req.restingHr),
            now = now,
        )
        if (!ok) throw conflict(null)
        return profiles.find(userId) ?: throw notFound()
    }

    /**
     * An unchanged value keeps its provenance (e.g. a value a device measured);
     * a changed value was typed by the user.
     */
    private fun source(old: Int?, oldSource: ValueSource?, new: Int?): ValueSource? = when {
        new == null -> null
        new == old -> oldSource
        else -> ValueSource.USER_ENTERED
    }

    private fun notFound() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Profile not found")

    private fun conflict(currentVersion: Long?) = ApiException(
        HttpStatus.PRECONDITION_FAILED,
        ErrorCodes.VERSION_CONFLICT,
        "Profile was changed elsewhere",
        "Reload the profile and apply your changes again." +
            (currentVersion?.let { " Current version is $it." } ?: ""),
    )
}
