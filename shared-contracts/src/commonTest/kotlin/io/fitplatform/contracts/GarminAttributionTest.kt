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
        assertEquals("Garmin Forerunner 965", garminAttribution(ActivitySource.FIT_UPLOAD, DeviceDto("GARMIN", "FR965")))
        assertEquals("Garmin", garminAttribution(ActivitySource.FIT_UPLOAD, DeviceDto("garmin")))
        assertEquals("Garmin", garminAttribution(ActivitySource.GARMIN, null))
        assertNull(garminAttribution(ActivitySource.FIT_UPLOAD, DeviceDto("WAHOO_FITNESS", "ELEMNT")))
    }

    @Test
    fun deviceNamesReadAsWords() {
        assertEquals("Garmin Forerunner 965", DeviceDto("GARMIN", "FR965").displayName())
        assertEquals("Wahoo Fitness ELEMNT_BOLT", DeviceDto("WAHOO_FITNESS", "ELEMNT_BOLT").displayName())
        assertEquals("Wahoo Fitness", DeviceDto("WAHOO_FITNESS", null).displayName())
    }

    @Test
    fun garminWatchesAreCalledWhatGarminCallsThem() {
        val names = mapOf(
            "FR265_SMALL" to "Forerunner 265S",
            "FR265_LARGE" to "Forerunner 265",
            "FR255_SMALL_MUSIC" to "Forerunner 255S Music",
            "FR645M_ASIA" to "Forerunner 645 Music",
            "FR945_LTE" to "Forerunner 945 LTE",
            "FR235_CHINA_NFC" to "Forerunner 235",
            "FR735XT" to "Forerunner 735XT",
            "EPIX_GEN2" to "epix (Gen 2)",
            "EPIX_GEN2_APAC" to "epix (Gen 2)",
            "EPIX_GEN2_PRO_47" to "epix Pro (Gen 2)",
            "FENIX7X_PRO_SOLAR" to "fēnix 7X Pro Solar",
            "FENIX8_SMALL" to "fēnix 8",
            "FENIX3_HR_SEA" to "fēnix 3 HR",
            "VIVOACTIVE4_SMALL" to "vívoactive 4S",
            "VIVO_ACTIVE_HR" to "vívoactive HR",
            "VENUSQ2MUSIC" to "Venu Sq 2 Music",
            "VENU2_PLUS" to "Venu 2 Plus",
            "INSTINCT3_AMOLED_45MM" to "Instinct 3 AMOLED",
            "ENDURO2" to "Enduro 2",
            "MARQ_GEN2_AVIATOR" to "MARQ Aviator (Gen 2)",
            "EDGE_1040" to "Edge 1040",
            "EDGE_EXPLORE2" to "Edge Explore 2",
            // Not a watch's code, or already a name: as they are.
            "CONNECT" to "CONNECT",
            "Forerunner 965" to "Forerunner 965",
        )
        assertEquals(names.values.toList(), names.keys.map { DeviceDto("GARMIN", it).displayName().removePrefix("Garmin ") })
    }
}
