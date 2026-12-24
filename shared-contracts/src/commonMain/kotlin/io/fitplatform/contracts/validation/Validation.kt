package io.fitplatform.contracts.validation

import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.IllegalTimeZoneException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus

/**
 * Validation rules shared by client (instant form feedback) and server (authoritative).
 * Every function returns an empty list when the input is valid.
 */
object Validation {
    const val PASSWORD_MIN = 8
    const val PASSWORD_MAX = 128
    const val DISPLAY_NAME_MAX = 60
    const val EMAIL_MAX = 254
    const val EMAIL_CODE_LENGTH = 6
    const val USERNAME_MIN = 3
    const val USERNAME_MAX = 20
    const val PHONE_MAX = 32

    private val emailRegex = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    private val usernameRegex = Regex("^[a-z0-9_]{$USERNAME_MIN,$USERNAME_MAX}$")

    private val phoneRegex = Regex("^\\+?[0-9 ().-]+$")

    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun email(email: String, field: String = "email"): List<FieldError> {
        val e = normalizeEmail(email)
        return when {
            e.isEmpty() -> listOf(FieldError(field, "REQUIRED", "Enter your email address"))
            e.length > EMAIL_MAX || !emailRegex.matches(e) ->
                listOf(FieldError(field, "INVALID_EMAIL", "Enter a valid email address"))
            else -> emptyList()
        }
    }

    fun normalizeUsername(username: String): String = username.trim().lowercase()

    /** No @ in it, so that it is never taken for an email. */
    fun username(username: String, field: String = "username"): List<FieldError> =
        if (usernameRegex.matches(normalizeUsername(username))) emptyList() else listOf(FieldError(field, "INVALID_USERNAME", "Use $USERNAME_MIN to $USERNAME_MAX letters, numbers or _"))

    fun newPassword(password: String, field: String = "password"): List<FieldError> = when {
        password.length < PASSWORD_MIN ->
            listOf(FieldError(field, "TOO_SHORT", "Use at least $PASSWORD_MIN characters"))
        password.length > PASSWORD_MAX ->
            listOf(FieldError(field, "TOO_LONG", "Use at most $PASSWORD_MAX characters"))
        password.isBlank() ->
            listOf(FieldError(field, "BLANK", "Password cannot be only spaces"))
        else -> emptyList()
    }

    /** A number as people write it: digits, with an optional + first and spaces, dots, dashes and brackets among them. Blank is none. */
    fun phone(phone: String, field: String = "phone"): List<FieldError> {
        val p = phone.trim()
        val digits = p.count { it in '0'..'9' }
        val ok = p.isEmpty() || (p.length <= PHONE_MAX && digits in 6..15 && phoneRegex.matches(p))
        return if (ok) emptyList() else listOf(FieldError(field, "INVALID_PHONE", "Enter a valid phone number"))
    }

    fun displayName(name: String, field: String = "displayName"): List<FieldError> {
        val n = name.trim()
        return when {
            n.isEmpty() -> listOf(FieldError(field, "REQUIRED", "Enter your name"))
            n.length > DISPLAY_NAME_MAX ->
                listOf(FieldError(field, "TOO_LONG", "Use at most $DISPLAY_NAME_MAX characters"))
            else -> emptyList()
        }
    }

    fun timezone(id: String, field: String = "timezone"): List<FieldError> = try {
        TimeZone.of(id)
        emptyList()
    } catch (_: IllegalTimeZoneException) {
        listOf(FieldError(field, "INVALID_TIMEZONE", "Unknown time zone \"$id\""))
    }

    fun register(r: RegisterRequest): List<FieldError> =
        email(r.email) + newPassword(r.password) + displayName(r.displayName) + timezone(r.timezone) + r.username?.let { username(it) }.orEmpty()

    fun login(r: LoginRequest): List<FieldError> = buildList {
        if (r.email.isBlank()) add(FieldError("email", "REQUIRED", "Enter your username or email"))
        if (r.password.isEmpty()) add(FieldError("password", "REQUIRED", "Enter your password"))
    }

    /** Six digits, however they are spaced. */
    fun emailCode(code: String, field: String): List<FieldError> =
        if (code.count { it in '0'..'9' } == EMAIL_CODE_LENGTH) emptyList() else listOf(FieldError(field, "INVALID_CODE", "Enter the $EMAIL_CODE_LENGTH digits"))

    fun resetPassword(r: ResetPasswordRequest): List<FieldError> =
        email(r.email) + emailCode(r.code, "code") + newPassword(r.newPassword, "newPassword")

    /** [today] is the user's local date; injected so the rule is testable and clock-free. */
    fun profile(p: UpdateProfileRequest, today: LocalDate): List<FieldError> = buildList {
        addAll(displayName(p.displayName))
        addAll(timezone(p.timezone))
        p.birthDate?.let {
            val oldest = LocalDate(1900, 1, 1)
            val youngest = today.minus(DatePeriod(years = 10))
            if (it < oldest || it > youngest) {
                add(FieldError("birthDate", "OUT_OF_RANGE", "Enter a birth date between 1900 and $youngest"))
            }
        }
        p.heightCm?.let { range("heightCm", it, 50.0, 260.0, "cm")?.let(::add) }
        p.weightKg?.let { range("weightKg", it, 20.0, 400.0, "kg")?.let(::add) }
        p.maxHr?.let { range("maxHr", it.toDouble(), 100.0, 230.0, "bpm")?.let(::add) }
        p.restingHr?.let { range("restingHr", it.toDouble(), 25.0, 120.0, "bpm")?.let(::add) }
        if (p.maxHr != null && p.restingHr != null && p.restingHr >= p.maxHr) {
            add(FieldError("restingHr", "NOT_BELOW_MAX", "Resting heart rate must be below max heart rate"))
        }
        val days = p.preferredRestDays
        if (days.any { it !in 1..7 } || days.toSet().size != days.size) {
            add(FieldError("preferredRestDays", "INVALID_DAYS", "Rest days must be distinct days 1 (Mon) to 7 (Sun)"))
        } else if (days.size > 6) {
            add(FieldError("preferredRestDays", "TOO_MANY", "Leave at least one training day"))
        }
    }

    private fun range(field: String, v: Double, min: Double, max: Double, unit: String): FieldError? =
        if (v.isNaN() || v < min || v > max) {
            FieldError(field, "OUT_OF_RANGE", "Enter a value between ${fmt(min)} and ${fmt(max)} $unit")
        } else {
            null
        }

    private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
}
