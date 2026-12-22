package io.fitplatform.backend.training

import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import kotlin.test.Test
import kotlin.test.assertEquals

class HrZonesTest {
    @Test
    fun `Garmin's zones as ranges that don't overlap`() {
        val z = HrZones(listOf(123, 150, 166, 179, 187), 208).ranges()
        assertEquals(HeartRateZoneDto(2, 150, 165), z[1])
        assertEquals(HeartRateZoneDto(5, 187, 208), z[4])
        assertEquals(4, HrZones(listOf(123, 150, 166, 179, 187), null).ranges().size, "zone 5 has no end")
    }

    @Test
    fun `without Garmin's they are shares of the maximum`() {
        assertEquals(listOf(100, 120, 140, 160, 180), HrZones.ofMax(200).floors)
    }
}
