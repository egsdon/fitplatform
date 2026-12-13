package io.fitplatform.backend

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.profile.ValueSource
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProfileTest : IntegrationTest() {

    @Autowired
    private lateinit var jdbc: JdbcClient

    private fun ProfileDto.toUpdate() = UpdateProfileRequest(
        displayName, timezone, unitSystem, birthDate, sex, heightCm, weightKg, maxHr, restingHr, preferredRestDays,
    )

    @Test
    fun `new profile has defaults and an ETag matching its version`() {
        val token = register().accessToken
        val res = perform(get(ApiPaths.ME_PROFILE, token))
        val profile = res.decode<ProfileDto>()
        assertEquals(0, profile.version)
        assertEquals("\"0\"", res.response.getHeader("ETag"))
        assertEquals(UnitSystem.METRIC, profile.unitSystem)
        assertEquals(Sex.UNSPECIFIED, profile.sex)
        assertNull(profile.maxHr)
        assertEquals(emptyList(), profile.preferredRestDays)
    }

    @Test
    fun `update bumps the version and marks typed values as user-entered`() {
        val token = register().accessToken
        val update = UpdateProfileRequest(
            displayName = "Ada Lovelace",
            timezone = "America/New_York",
            unitSystem = UnitSystem.IMPERIAL,
            birthDate = LocalDate(1990, 12, 10),
            sex = Sex.FEMALE,
            heightCm = 168.5,
            weightKg = 58.0,
            maxHr = 188,
            restingHr = 46,
            preferredRestDays = listOf(5, 1),
        )
        val res = perform(put(ApiPaths.ME_PROFILE, update, token).header("If-Match", "\"0\""))
        assertEquals(200, res.response.status, res.response.contentAsString)
        val saved = res.decode<ProfileDto>()
        assertEquals(1, saved.version)
        assertEquals("\"1\"", res.response.getHeader("ETag"))
        assertEquals(update.copy(preferredRestDays = listOf(1, 5)), saved.toUpdate())
        assertEquals(ValueSource.USER_ENTERED, saved.maxHrSource)
        assertEquals(ValueSource.USER_ENTERED, saved.restingHrSource)

        // Another device reading the profile sees the change.
        assertEquals(saved, perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>())
    }

    @Test
    fun `stale If-Match is rejected so concurrent edits are never lost`() {
        val token = register().accessToken
        val original = perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>()
        val phone = perform(put(ApiPaths.ME_PROFILE, original.toUpdate().copy(displayName = "From phone"), token).header("If-Match", "0"))
        assertEquals(200, phone.response.status)

        val tablet = perform(put(ApiPaths.ME_PROFILE, original.toUpdate().copy(displayName = "From tablet"), token).header("If-Match", "0"))
        assertEquals(ErrorCodes.VERSION_CONFLICT, tablet.problem(412).code)
        assertEquals("From phone", perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>().displayName)
    }

    @Test
    fun `update without If-Match is refused`() {
        val token = register().accessToken
        val p = perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>()
        assertEquals(ErrorCodes.PRECONDITION_REQUIRED, perform(put(ApiPaths.ME_PROFILE, p.toUpdate(), token)).problem(428).code)
    }

    @Test
    fun `invalid values are reported per field`() {
        val token = register().accessToken
        val p = perform(get(ApiPaths.ME_PROFILE, token)).decode<ProfileDto>()
        val bad = p.toUpdate().copy(timezone = "Nowhere/Land", maxHr = 300, preferredRestDays = listOf(1, 2, 3, 4, 5, 6, 7))
        val problem = perform(put(ApiPaths.ME_PROFILE, bad, token).header("If-Match", "0")).problem(400)
        assertEquals(setOf("timezone", "maxHr", "preferredRestDays"), problem.fieldErrors.map { it.field }.toSet())
    }

    @Test
    fun `unchanged values keep their original source`() {
        val tokens = register()
        // Simulate a max HR measured by a device (written by a later integration phase).
        jdbc.sql("update user_profile set max_hr = 191, max_hr_source = 'MEASURED' where user_id = :id")
            .param("id", UUID.fromString(tokens.userId)).update()
        val p = perform(get(ApiPaths.ME_PROFILE, tokens.accessToken)).decode<ProfileDto>()

        val renamed = perform(put(ApiPaths.ME_PROFILE, p.toUpdate().copy(displayName = "Renamed"), tokens.accessToken).header("If-Match", "0"))
            .decode<ProfileDto>()
        assertEquals(ValueSource.MEASURED, renamed.maxHrSource)

        val retyped = perform(put(ApiPaths.ME_PROFILE, renamed.toUpdate().copy(maxHr = 185), tokens.accessToken).header("If-Match", "1"))
            .decode<ProfileDto>()
        assertEquals(ValueSource.USER_ENTERED, retyped.maxHrSource)
    }

    @Test
    fun `each user only ever sees their own profile`() {
        val a = register(displayName = "A")
        val b = register(displayName = "B")
        assertEquals("A", perform(get(ApiPaths.ME_PROFILE, a.accessToken)).decode<ProfileDto>().displayName)
        assertEquals("B", perform(get(ApiPaths.ME_PROFILE, b.accessToken)).decode<ProfileDto>().displayName)
    }
}
