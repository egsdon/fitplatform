package io.fitplatform.shared

import io.fitplatform.domain.HourSettings
import io.fitplatform.shared.activities.ActivityFormat
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class HoursTest {
    private val kept = object : HourSettings { override var twentyFour: Boolean? = null; override var zoneCountry: String? = null }

    @AfterTest
    fun back() = Hours.pick(true)

    @Test
    fun the_phone_decides_until_one_is_picked() {
        Hours.start(kept) { false }
        assertEquals("6:05 PM", Hours.time(18, 5))
        Hours.pick(true)
        Hours.start(kept) { false }
        assertEquals("18:05", Hours.time(18, 5))
    }

    @Test
    fun a_run_of_the_last_day_says_how_long_ago() {
        val now = Instant.parse("2026-12-16T20:00:00Z")
        fun at(t: String) = ActivityFormat.feedTime(Instant.parse(t), 0, TimeZone.UTC, now).english()
        assertEquals("7 hours ago", at("2026-12-16T12:30:00Z"))
        assertEquals("1 hour ago", at("2026-12-16T18:40:00Z"))
        assertEquals("20 minutes ago", at("2026-12-16T19:40:00Z"))
        assertEquals("Tuesday, 19:59", at("2026-12-15T19:59:00Z"))
    }

    @Test
    fun midnight_and_noon_are_twelve() {
        Hours.start(kept) { false }
        assertEquals(listOf("12:00 AM", "12:00 PM", "11:59 PM"), listOf(Hours.time(0, 0), Hours.time(12, 0), Hours.time(23, 59)))
        assertEquals(listOf("12 AM", "1 PM"), listOf(Hours.full(0), Hours.full(13)))
        Hours.pick(true)
        assertEquals(listOf("00:00", "13:00", "9"), listOf(Hours.full(0), Hours.full(13), Hours.short(9)))
    }
}
