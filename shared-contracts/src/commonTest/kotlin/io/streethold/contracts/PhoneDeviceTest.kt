package io.streethold.contracts

import io.streethold.contracts.api.activity.DeviceDto
import io.streethold.contracts.fit.PHONE_MAKER
import io.streethold.contracts.fit.PHONE_PRODUCT
import io.streethold.contracts.fit.isPhone
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhoneDeviceTest {

    @Test
    fun runsFromBeforeTheNewNameAreStillThePhones() {
        assertTrue(DeviceDto(PHONE_MAKER, PHONE_PRODUCT).isPhone)
        assertTrue(DeviceDto("development", "FitPlatform").isPhone)
        assertFalse(DeviceDto("GARMIN", "FitPlatform").isPhone)
        assertFalse(DeviceDto(PHONE_MAKER, "FR965").isPhone)
    }
}
