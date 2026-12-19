package io.fitplatform.contracts

import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.DeviceDto
import io.fitplatform.contracts.api.activity.displayName
import io.fitplatform.contracts.api.activity.garminAttribution
import io.fitplatform.contracts.api.activity.garminSourced
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Garmin's API brand guidelines: Garmin data names its device, "Garmin [device model]", or "Garmin" without one. */
class GarminAttributionTest {

    @Test
    fun garminDevicesAndGarminItselfAreGarminSourced() {
        assertTrue(garminSourced(ActivitySource.FIT_UPLOAD, DeviceDto("GARMIN", "FR965")))
        assertTrue(garminSourced(ActivitySource.GARMIN, null))
        assertFalse(garminSourced(ActivitySource.FIT_UPLOAD, DeviceDto("WAHOO_FITNESS", "ELEMNT")))
        assertFalse(garminSourced(ActivitySource.MANUAL, null))
    }

    @Test
    fun theAttributionNamesTheModelWhenKnown() {
        assertEquals("Garmin FR965", garminAttribution(ActivitySource.FIT_UPLOAD, DeviceDto("GARMIN", "FR965")))
        assertEquals("Garmin", garminAttribution(ActivitySource.FIT_UPLOAD, DeviceDto("garmin")))
        assertEquals("Garmin", garminAttribution(ActivitySource.GARMIN, null))
        assertNull(garminAttribution(ActivitySource.FIT_UPLOAD, DeviceDto("WAHOO_FITNESS", "ELEMNT")))
    }

    @Test
    fun deviceNamesReadAsWords() {
        assertEquals("Garmin FR965", DeviceDto("GARMIN", "FR965").displayName())
        assertEquals("Wahoo Fitness", DeviceDto("WAHOO_FITNESS", null).displayName())
    }
}
