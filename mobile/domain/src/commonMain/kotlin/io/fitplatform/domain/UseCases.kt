package io.fitplatform.domain

import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.validation.Validation
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * Validates with the same rules as the server before any network call, so most mistakes are
 * reported instantly and offline. The server re-validates authoritatively.
 */
class RegisterUseCase(private val auth: AuthRepository) {
    suspend operator fun invoke(email: String, password: String, displayName: String, timezone: String, username: String, inviteCode: String? = null, emailCode: String? = null): Outcome<Unit> {
        if (emailCode != null) Validation.emailCode(emailCode, "emailCode").let { if (it.isNotEmpty()) return Outcome.Failure(it.toValidationError()) }
        val errors = Validation.register(RegisterRequest(email, password, displayName, timezone, username = username))
        if (errors.isNotEmpty()) return Outcome.Failure(errors.toValidationError())
        return auth.register(Validation.normalizeEmail(email), password, displayName.trim(), timezone, Validation.normalizeUsername(username), inviteCode?.trim()?.takeIf { it.isNotEmpty() }, emailCode)
    }
}

class ResetPasswordUseCase(private val auth: AuthRepository) {
    suspend fun sendCode(email: String): Outcome<Unit> {
        val errors = Validation.email(email)
        if (errors.isNotEmpty()) return Outcome.Failure(errors.toValidationError())
        return auth.forgotPassword(Validation.normalizeEmail(email))
    }

    suspend operator fun invoke(email: String, code: String, newPassword: String): Outcome<Unit> {
        val errors = Validation.resetPassword(ResetPasswordRequest(email, code, newPassword))
        if (errors.isNotEmpty()) return Outcome.Failure(errors.toValidationError())
        return auth.resetPassword(Validation.normalizeEmail(email), code, newPassword)
    }
}

class LoginUseCase(private val auth: AuthRepository) {
    suspend operator fun invoke(email: String, password: String): Outcome<Unit> {
        val errors = buildList {
            if (email.isBlank()) add(FieldError("email", "REQUIRED", "Enter your username or email"))
            if (password.isEmpty()) add(FieldError("password", "REQUIRED", "Enter your password"))
        }
        if (errors.isNotEmpty()) return Outcome.Failure(errors.toValidationError())
        return auth.login(Validation.normalizeEmail(email), password)
    }
}

class SaveProfileUseCase(
    private val profiles: ProfileRepository,
    private val clock: Clock = ServerClock,
) {
    suspend operator fun invoke(draft: ProfileDraft, expectedVersion: Long): Outcome<Profile> {
        val zone = runCatching { TimeZone.of(draft.timezone) }.getOrDefault(TimeZone.UTC)
        val today = clock.now().toLocalDateTime(zone).date
        val errors = Validation.profile(draft.toRequest(), today)
        if (errors.isNotEmpty()) return Outcome.Failure(errors.toValidationError())
        return profiles.update(draft.copy(displayName = draft.displayName.trim()), expectedVersion)
    }
}

fun ProfileDraft.toRequest() = UpdateProfileRequest(
    displayName = displayName,
    timezone = timezone,
    unitSystem = unitSystem,
    birthDate = birthDate,
    sex = sex,
    heightCm = heightCm,
    weightKg = weightKg,
    maxHr = maxHr,
    restingHr = restingHr,
    preferredRestDays = preferredRestDays.sorted(),
)

fun List<FieldError>.toValidationError() =
    AppError.Validation(fieldErrors = associate { it.field to it.message.inYourLanguage() })
