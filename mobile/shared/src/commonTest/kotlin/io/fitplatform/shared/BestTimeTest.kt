package io.fitplatform.shared

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.Forecast
import io.fitplatform.domain.HourWeather
import io.fitplatform.domain.Place
import io.fitplatform.domain.WeatherKind
import io.fitplatform.shared.sky.BestTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class BestTimeTest {
    private val zone = TimeZone.of("Europe/Berlin")
    private val place = Place.around(52.5, 13.4)

    /** A day in July and one in December, from midnight in Berlin. */
    private val summer = LocalDate(2026, 7, 14) to Instant.parse("2026-07-13T22:00:00Z")
    private val winter = LocalDate(2026, 12, 22) to Instant.parse("2026-12-21T23:00:00Z")

    private fun day(on: Pair<LocalDate, Instant>, hour: (Int) -> HourWeather) = Forecast(place, on.second, (0 until 26).map { hour(it).copy(at = on.second + it.hours) })
    private fun fine(c: Double) = HourWeather(Instant.fromEpochSeconds(0), WeatherKind.CLEAR, c, c, 0, 0.0, 8.0)
    private val wet = fine(8.0).copy(kind = WeatherKind.RAIN, rainChance = 90, rainMm = 1.2)

    private fun best(on: Pair<LocalDate, Instant>, f: Forecast?, from: Int = 0, minutes: Int = 45, usual: Int? = null) =
        BestTime.of(f, on.first, on.second + from.hours, zone, minutes * 60, usual, asOf = on.second)

    @Test
    fun `a fine day is best at your own hour and the dark counts against it`() {
        val day = day(winter) { fine(8.0) }
        assertEquals(11, best(winter, day, usual = 11)?.bestHour?.hour)
        assertEquals(15, best(winter, day, usual = 18)?.bestHour?.hour, "the last hour with light all the way")
        assertEquals(8, best(winter, day)?.bestHour?.hour, "nothing known: the first in daylight")
    }

    @Test
    fun `hot days are for the cool hours`() {
        val day = day(summer) { h -> fine(if (h in 10..19) 31.0 else 17.0) }
        assertEquals(9, best(summer, day, usual = 12, minutes = 40)?.bestHour?.hour)
        assertEquals(20, best(summer, day, from = 11, minutes = 40)?.bestHour?.hour, "the morning is gone")
    }

    @Test
    fun `it stays dry for the whole run and never goes into a storm`() {
        val gap = day(winter) { h -> if (h in 13..14 || h == 10) fine(8.0) else wet }
        assertEquals(10, best(winter, gap, minutes = 60)?.bestHour?.hour)
        assertEquals(13, best(winter, gap, minutes = 90)?.bestHour?.hour)
        val storm = day(summer) { h -> if (h in 9..20) fine(16.0).copy(storm = true) else wet }
        assertEquals(false, best(summer, storm)?.bestHour?.weather?.storm)
        assertNull(best(summer, day(summer) { fine(16.0).copy(storm = true) }))
    }

    @Test
    fun `nothing is claimed too late or without a forecast that is fresh`() {
        val day = day(winter) { fine(8.0) }
        assertNull(best(winter, null))
        assertNull(best(winter, day, from = 21), "one hour is no choice")
        assertNull(BestTime.of(day, winter.first, winter.second + 13.hours, zone, 2700, null), "thirteen hours old")
        assertNull(best(LocalDate(2026, 12, 24) to winter.second, day))
        val hours = assertNotNull(BestTime.of(day, winter.first, winter.second + 9.hours + 31.minutes, zone, 2700, null, asOf = winter.second)).hours
        assertEquals(10..21, hours.first().hour..hours.last().hour, "the hour under way is half over")
    }

    @Test
    fun `the words`() {
        val h = assertNotNull(best(winter, day(winter) { wet.copy(windKmh = 35.0) }, usual = 12)).bestHour
        assertEquals("Rain, 8°, windy, daylight", BestTime.words(h, UnitSystem.METRIC).english())
        assertEquals("Dry, 46°, dark", BestTime.words(h.copy(weather = fine(8.0), light = false, lightAtFirst = false), UnitSystem.IMPERIAL).english())
        val four = best(winter, day(winter) { fine(8.0) }, from = 16)!!.hours.first()
        assertEquals("16 Dry, 8°, getting dark", "${four.hour} ${BestTime.words(four, UnitSystem.METRIC).english()}")
        assertEquals("Snow, -2°, dark", BestTime.words(h.copy(weather = fine(-2.0).copy(kind = WeatherKind.SNOW), light = false, lightAtFirst = false), UnitSystem.METRIC).english())
    }
}
