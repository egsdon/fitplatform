package io.fitplatform.contracts

import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.validation.Validation
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ValidationTest {
    private val today = LocalDate(2026, 12, 13)
    private val valid = UpdateProfileRequest(
        displayName = "Runner",
        timezone = "Europe/Belgrade",
        unitSystem = UnitSystem.METRIC,
        birthDate = LocalDate(1995, 5, 1),
        heightCm = 180.0,
        weightKg = 72.5,
        maxHr = 192,
        restingHr = 48,
        preferredRestDays = listOf(1, 5),
    )

    private fun codes(p: UpdateProfileRequest) = Validation.profile(p, today).map { "${it.field}:${it.code}" }

    @Test
    fun validProfilePasses() = assertEquals(emptyList(), codes(valid))

    @Test
    fun rejectsUnknownTimezone() =
        assertEquals(listOf("timezone:INVALID_TIMEZONE"), codes(valid.copy(timezone = "Mars/Olympus")))

    @Test
    fun rejectsOutOfRangeBodyValues() {
        assertEquals(listOf("heightCm:OUT_OF_RANGE"), codes(valid.copy(heightCm = 20.0)))
        assertEquals(listOf("weightKg:OUT_OF_RANGE"), codes(valid.copy(weightKg = Double.NaN)))
        assertEquals(listOf("maxHr:OUT_OF_RANGE"), codes(valid.copy(maxHr = 260)))
    }

    @Test
    fun restingHrMustBeBelowMax() =
        assertEquals(listOf("restingHr:NOT_BELOW_MAX"), codes(valid.copy(maxHr = 110, restingHr = 110)))

    @Test
    fun birthDateMustBePlausible() {
        assertEquals(listOf("birthDate:OUT_OF_RANGE"), codes(valid.copy(birthDate = LocalDate(2020, 1, 1))))
        assertEquals(listOf("birthDate:OUT_OF_RANGE"), codes(valid.copy(birthDate = LocalDate(1899, 12, 31))))
    }

    @Test
    fun restDaysMustBeDistinctIsoDaysAndLeaveATrainingDay() {
        assertEquals(listOf("preferredRestDays:INVALID_DAYS"), codes(valid.copy(preferredRestDays = listOf(1, 1))))
        assertEquals(listOf("preferredRestDays:INVALID_DAYS"), codes(valid.copy(preferredRestDays = listOf(0))))
        assertEquals(listOf("preferredRestDays:TOO_MANY"), codes(valid.copy(preferredRestDays = (1..7).toList())))
    }

    @Test
    fun registerCollectsAllFieldErrors() {
        val errors = Validation.register(RegisterRequest("not-an-email", "short", " ", "Nowhere/Land"))
        assertEquals(
            setOf("email", "password", "displayName", "timezone"),
            errors.map { it.field }.toSet(),
        )
    }

    @Test
    fun emailIsNormalized() {
        assertEquals("runner@example.com", Validation.normalizeEmail("  Runner@Example.COM "))
        assertTrue(Validation.email("  Runner@Example.COM ").isEmpty())
    }

    @Test
    fun phoneNumbersAsPeopleWriteThem() {
        listOf("", "+383 44 123 456", "044-123-456", "(044) 123.456").forEach { assertEquals(emptyList(), Validation.phone(it), it) }
        listOf("12345", "call me", "+", "1234567890123456", "44+123456").forEach { assertEquals("INVALID_PHONE", Validation.phone(it).single().code, it) }
    }
}
