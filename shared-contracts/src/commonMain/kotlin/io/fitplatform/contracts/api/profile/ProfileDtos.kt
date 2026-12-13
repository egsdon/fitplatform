package io.fitplatform.contracts.api.profile

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
enum class UnitSystem { METRIC, IMPERIAL }

@Serializable
enum class Sex { FEMALE, MALE, OTHER, UNSPECIFIED }

/** Where a value came from. Estimates are never presented as measurements. */
@Serializable
enum class ValueSource { MEASURED, CALCULATED, USER_ENTERED }

@Serializable
data class ProfileDto(
    val userId: String,
    val email: String,
    val displayName: String,
    val timezone: String,
    val unitSystem: UnitSystem,
    val birthDate: LocalDate? = null,
    val sex: Sex = Sex.UNSPECIFIED,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val maxHr: Int? = null,
    val maxHrSource: ValueSource? = null,
    val restingHr: Int? = null,
    val restingHrSource: ValueSource? = null,
    /** ISO day numbers, 1 = Monday … 7 = Sunday. */
    val preferredRestDays: List<Int> = emptyList(),
    /** Optimistic-locking version; send it back in `If-Match` when updating. */
    val version: Long,
    @Serializable(with = IsoInstantSerializer::class)
    val updatedAt: Instant,
)

/**
 * Full replacement of the user-editable profile fields (`PUT /me/profile`).
 * Must be sent with `If-Match: <version>`.
 */
@Serializable
data class UpdateProfileRequest(
    val displayName: String,
    val timezone: String,
    val unitSystem: UnitSystem,
    val birthDate: LocalDate? = null,
    val sex: Sex = Sex.UNSPECIFIED,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val maxHr: Int? = null,
    val restingHr: Int? = null,
    val preferredRestDays: List<Int> = emptyList(),
)
