package io.fitplatform.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkyTest {
    private fun winter(hour: Float) = SkyTime(hour, sunrise = 7f, sunset = 16.25f)

    @Test
    fun `it is dark at night and light by day`() {
        assertEquals(1f, winter(0f).dark)
        assertEquals(1f, winter(23.9f).dark)
        assertEquals(1f, winter(4f).dark)
        assertEquals(0f, winter(12f).dark)
        assertTrue(winter(17f).dark in 0.1f..0.9f)
    }

    @Test
    fun `the sun is up between sunrise and sunset only`() {
        assertEquals(0f, winter(7f).sun, 0.001f)
        assertEquals(1f, winter(16.25f).sun, 0.001f)
        assertTrue(winter(22f).sun > 1f)
        assertTrue(winter(3f).sun > 1f)
    }

    @Test
    fun `the sun and the moon keep to the right of words`() {
        assertEquals(20f, acrossSky(0f, 400f, 20f, words = false))
        assertEquals(380f, acrossSky(1f, 400f, 20f, words = false))
        for (k in listOf(0f, 0.3f, 1f)) assertTrue(acrossSky(k, 400f, 20f, words = true) in 300f..380f)
        assertTrue(acrossSky(0.2f, 400f, 20f, words = true) < acrossSky(0.8f, 400f, 20f, words = true), "still on their way")
    }

    @Test
    fun `the moon comes after sunset and goes at sunrise over midnight`() {
        assertNull(winter(12f).moon)
        assertNull(winter(16.5f).moon)
        val before = assertNotNull(winter(23.5f).moon)
        val after = assertNotNull(winter(0.5f).moon)
        assertTrue(before < after)
        assertTrue(assertNotNull(winter(6.9f).moon) > 0.98f)
    }

    /** No jump anywhere in a day, in winter, in summer, and where the sun hardly rises or sets. */
    @Test
    fun `colours turn into each other`() {
        for ((rise, set) in listOf(7f to 16.25f, 5f to 20.4f, 11f to 13f, 2.5f to 23.4f)) {
            var last = skyColors(SkyTime(0f, rise, set))
            for (minute in 1..24 * 60) {
                val now = skyColors(SkyTime(minute / 60f % 24f, rise, set))
                val jump = maxOf(change(last.top, now.top), change(last.low, now.low), change(last.ground, now.ground))
                assertTrue(jump < 0.12f, "a jump of $jump at minute $minute with sunrise $rise")
                last = now
            }
        }
    }

    private fun change(a: Color, b: Color) = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

    /** White words stand on the upper half of the sky, and the page's own on its ground, at any hour and in any weather. */
    @Test
    fun `words can be read on every sky`() {
        for (quarter in 0 until 96) for (weather in SkyWeather.entries) {
            val time = winter(quarter / 4f)
            val c = skyColors(time).under(weather, time.dark)
            for (behind in listOf(c.top, c.middle)) assertTrue(contrast(FitColors.White, behind) >= 4.5f, "${contrast(FitColors.White, behind)} at ${time.hour} in $weather")
            val look = FitLook(c.ground)
            for (behind in listOf(look.ground, look.top, look.raised)) {
                assertTrue(contrast(FitColors.Muted, behind) >= 4.5f)
                assertTrue(contrast(FitColors.Accent, behind) >= 4.5f)
            }
        }
        assertTrue(contrast(FitColors.OnAccent, FitColors.Accent) >= 4.5f)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (x, y) = a.luminance() to b.luminance()
        return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
    }

    @Test
    fun `a line through values meets them and stays between them`() {
        val v = listOf(0f, 8f, 0f, 6f)
        assertEquals(0f, smoothThrough(v, 0f))
        assertEquals(6f, smoothThrough(v, 1f), 0.001f)
        assertEquals(8f, smoothThrough(v, 1 / 3f), 0.01f)
        for (i in 0..100) assertTrue(smoothThrough(v, i / 100f) in 0f..8f)
        assertEquals(0f, smoothThrough(emptyList(), 0.5f))
        assertEquals(3f, smoothThrough(listOf(3f), 0.5f))
    }
}
