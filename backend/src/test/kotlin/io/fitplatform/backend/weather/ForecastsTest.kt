package io.fitplatform.backend.weather

import io.fitplatform.contracts.api.weather.WeatherSky
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ForecastsTest {
    private val message = javaClass.getResourceAsStream("/weather/rain.grb2")!!.readBytes()

    /** An hour's rain of 23 December 2026 as the weather service sent it; the numbers are from ECMWF's own reader (eccodes). */
    @Test
    fun `a field is read as the weather services read it`() {
        val field = Grib.read(message)
        assertEquals(1440 to 721, field.columns to field.rows)
        assertEquals(listOf(0f, 35.0625f, 38.75f, 40.6875f, 0f), listOf(0, 325130, 603834, 648137, 1038239).map { field.values[it] })
        assertEquals(293_685, field.values.count { it > 0 })
        assertEquals(104_209.9, field.values.sumOf { it.toDouble() }, 0.1)
        assertFailsWith<IllegalArgumentException> { Grib.read(message.copyOf(message.size / 2)) }
        assertFailsWith<IllegalArgumentException> { Grib.read("<html>busy</html>".toByteArray()) }
    }

    @Test
    fun `a place's weather is what lies between the grid's points around it`(@TempDir dir: Path) {
        val files = ForecastFiles(dir)
        val cells = ForecastFiles.COLUMNS * ForecastFiles.ALL_ROWS
        fun flat(x: Float) = FloatArray(cells) { x }
        // A degree warmer with each quarter of a degree east, from 0 °C at the meridian.
        val warm = FloatArray(cells) { 273.15f + it % ForecastFiles.COLUMNS % 100 }
        val at = Instant.parse("2026-12-24T06:00:00Z")
        files.write(at, Moment(warm, flat(270.15f), flat(3f), flat(4f), flat(0.4f), flat(1f), flat(80f), flat(0f)))
        val point = files.at(42.8, 21.1, at.plusSeconds(1800)).single()
        assertEquals(84.4, point.temperatureC, 0.01)
        assertEquals(listOf(-3.0, 18.0, 0.4, 80.0), listOf(point.feelsC, point.windKmh, point.rainMm, point.cloud).map { Math.round(it * 100) / 100.0 })
        assertEquals(WeatherSky.SNOW, point.sky())
        assertEquals(1, files.at(-59.9, -0.1, at).size, "also where the grid comes round again")
        assertNull(files.run)
        files.run = at
        files.forget(at.plusSeconds(3 * 3600))
        assertEquals(at to 0, files.run to files.at(42.8, 21.1, at).size)
    }

    @Test
    fun `hours are told as long as there is one for each, and whole days after`() {
        val start = Instant.parse("2026-12-24T00:00:00Z")
        fun point(hour: Int, rain: Double = 0.0, cloud: Double = 0.0, cape: Double = 0.0) = Point(start.plusSeconds(hour * 3600L), hour.toDouble(), hour - 2.0, 10.0, rain, cloud, false, cape)
        // Rain told at 2:00 fell from 1:00 on; a trace of it at 3:00 is only clouds.
        val points = listOf(point(0), point(1), point(2, rain = 0.8, cape = 1500.0), point(3, rain = 0.1, cloud = 90.0)) + (9..51 step 6).map { point(it, rain = if (it == 27) 1.0 else 0.0) }
        val told = forecast(points, ZoneId.of("UTC"))
        assertEquals(listOf(WeatherSky.CLEAR, WeatherSky.RAIN, WeatherSky.CLEAR), told.hours.map { it.sky })
        assertEquals(listOf(false, true, true), told.hours.map { it.storm || it.rainMm == 0.1 })
        assertEquals(listOf("2026-12-24", "2026-12-25"), told.days.map { "${it.date}" })
        assertEquals(27.0 to 45.0, told.days[1].lowC to told.days[1].highC)
        assertEquals(WeatherSky.RAIN, told.days[1].sky, "6 mm over six hours")
    }
}
