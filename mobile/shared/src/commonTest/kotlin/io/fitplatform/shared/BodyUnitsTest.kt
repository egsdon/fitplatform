package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.profile.BodyUnits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BodyUnitsTest {
    @Test
    fun weightAndHeightReadInTheUnitsPicked() {
        assertEquals("70.5 kg", BodyUnits.weightOf("70.5", UnitSystem.METRIC)?.english())
        assertEquals("155 lb", BodyUnits.weightOf("70.5", UnitSystem.IMPERIAL)?.english())
        assertEquals("178 cm", BodyUnits.heightOf("178", UnitSystem.METRIC)?.english())
        assertEquals("5 ft 10 in", BodyUnits.heightOf("178", UnitSystem.IMPERIAL)?.english())
        assertEquals("6 ft 0 in", BodyUnits.heightOf("182", UnitSystem.IMPERIAL)?.english(), "never 5 ft 12")
        assertNull(BodyUnits.weightOf("", UnitSystem.IMPERIAL))
    }

    @Test
    fun whatIsPickedReadsTheSameOnceSaved() {
        for (lb in 67..440) assertEquals(lb, BodyUnits.pounds(BodyUnits.kgText(lb).toDouble()))
        for (inches in 36..95) assertEquals(inches, BodyUnits.inches(BodyUnits.cmText(inches).toDouble()))
        assertEquals("70.3", BodyUnits.kgText(155))
    }
}
