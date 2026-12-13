package io.fitplatform.contracts

import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class SerializationTest {
    @Test
    fun profileUsesIsoDatesAndInstantsAndRoundTrips() {
        val dto = ProfileDto(
            userId = "0193d6f2-0000-7000-8000-000000000001",
            email = "runner@example.com",
            displayName = "Runner",
            timezone = "Europe/Belgrade",
            unitSystem = UnitSystem.METRIC,
            birthDate = LocalDate(1995, 5, 1),
            maxHr = 192,
            maxHrSource = ValueSource.USER_ENTERED,
            version = 3,
            updatedAt = Instant.parse("2026-12-13T06:31:00Z"),
        )
        val json = ContractsJson.encodeToString(ProfileDto.serializer(), dto)
        assertTrue("\"birthDate\":\"1995-05-01\"" in json, json)
        assertTrue("\"updatedAt\":\"2026-12-13T06:31:00Z\"" in json, json)
        assertFalse("\"heightCm\"" in json, "nulls are omitted: $json")
        assertEquals(dto, ContractsJson.decodeFromString(ProfileDto.serializer(), json))
    }

    @Test
    fun unknownFieldsFromNewerServersAreIgnored() {
        val json = """{"title":"Conflict","status":409,"code":"VERSION_CONFLICT","futureField":42}"""
        val problem = ContractsJson.decodeFromString(ApiProblem.serializer(), json)
        assertEquals("VERSION_CONFLICT", problem.code)
        assertEquals(emptyList(), problem.fieldErrors)
    }
}
