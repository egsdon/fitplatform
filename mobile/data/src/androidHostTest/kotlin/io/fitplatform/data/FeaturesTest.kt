package io.fitplatform.data

import com.russhwolf.settings.MapSettings
import io.fitplatform.data.repository.FeaturesImpl
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeaturesTest {
    @Test
    fun firstPersonIsOffUntilItIsSwitchedOnAndStaysSo() {
        val phone = MapSettings()
        assertFalse(FeaturesImpl(phone).firstPerson)
        FeaturesImpl(phone).firstPerson = true
        assertTrue(FeaturesImpl(phone).firstPerson)
    }
}
