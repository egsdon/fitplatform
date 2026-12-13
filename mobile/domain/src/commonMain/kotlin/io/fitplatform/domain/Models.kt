package io.fitplatform.domain

import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

sealed interface SessionState {
    /** Reading stored credentials at startup. */
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class SignedIn(val userId: String) : SessionState
}

data class Profile(
    val userId: String,
    val email: String,
    val displayName: String,
    val timezone: String,
    val unitSystem: UnitSystem,
    val birthDate: LocalDate?,
    val sex: Sex,
    val heightCm: Double?,
    val weightKg: Double?,
    val maxHr: Int?,
    val maxHrSource: ValueSource?,
    val restingHr: Int?,
    val restingHrSource: ValueSource?,
    /** ISO day numbers, 1 = Monday … 7 = Sunday. */
    val preferredRestDays: Set<Int>,
    val version: Long,
    val updatedAt: Instant,
) {
    fun toDraft() = ProfileDraft(
        displayName, timezone, unitSystem, birthDate, sex, heightCm, weightKg, maxHr, restingHr, preferredRestDays,
    )
}

/** The editable part of a profile. */
data class ProfileDraft(
    val displayName: String,
    val timezone: String,
    val unitSystem: UnitSystem,
    val birthDate: LocalDate?,
    val sex: Sex,
    val heightCm: Double?,
    val weightKg: Double?,
    val maxHr: Int?,
    val restingHr: Int?,
    val preferredRestDays: Set<Int>,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }
