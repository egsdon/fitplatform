package io.fitplatform.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.sin

/**
 * A moment of a day somewhere, in hours of its local clock (16.5 is half past four), with that day's [sunrise] and
 * [sunset]. [moonAge] is how far the moon is through its phases: 0 new, 0.5 full.
 */
@Immutable
data class SkyTime(val hour: Float, val sunrise: Float, val sunset: Float, val moonAge: Float = 0.5f) {
    /** The hour counted on from the end of the last night, so the small hours come after the evening before them. */
    internal val since: Float
        get() {
            val first = sunrise - BEFORE_DAWN
            var h = (hour - first) % 24f
            if (h < 0) h += 24f
            return first + h
        }

    /** How dark it is, 0 by day to 1 at night: how much of the stars, the moon and a runner's lamp shows. */
    val dark: Float get() = maxOf(share((sunrise - 0.2f - since) / 1.1f), share((since - sunset - 0.4f) / 1.1f))

    /** How far the sun is from sunrise to sunset; outside 0 to 1 it is below the horizon. */
    val sun: Float get() = (since - sunrise) / (sunset - sunrise).coerceAtLeast(0.1f)

    /** How far the moon is on its way, from an hour after sunset to sunrise; null while it isn't up. */
    val moon: Float?
        get() {
            val rises = sunset + 1f
            val h = if (since < sunrise) since + 24f else since
            val length = sunrise + 24f - rises
            if (length <= 0f) return null
            return ((h - rises) / length).takeIf { it in 0f..1f }
        }

    internal companion object {
        const val BEFORE_DAWN = 1.3f
    }
}

enum class SkyWeather { CLEAR, CLOUDS, RAIN, SNOW }

/** The sky as it is now, for every page: [living] is whether things in it move. */
@Immutable
data class SkyNow(val time: SkyTime, val weather: SkyWeather = SkyWeather.CLEAR, val living: Boolean = true)

/** Now, where the reader runs. Dusk until something says otherwise, as in a picture made to share. */
val LocalSky = compositionLocalOf { SkyNow(SkyTime(17f, 7f, 16.5f), living = false) }

/** What a sky is painted with: three colours down the sky, two rows of hills, and the ground the page stands on. */
@Immutable
data class SkyColors(val top: Color, val middle: Color, val low: Color, val far: Color, val mid: Color, val ground: Color)

private fun colors(top: Long, middle: Long, low: Long, far: Long, mid: Long, ground: Long) =
    SkyColors(Color(top), Color(middle), Color(low), Color(far), Color(mid), Color(ground))

private val Night = colors(0xFF0A0D22, 0xFF141A38, 0xFF27305A, 0xFF1B2145, 0xFF141833, 0xFF0E1020)
private val Dawn = colors(0xFF2A2350, 0xFF8A4A6E, 0xFFFFB08A, 0xFF6A3F63, 0xFF3B2748, 0xFF13111F)
private val Day = colors(0xFF143A5C, 0xFF2C6788, 0xFF8FBFC4, 0xFF2E6470, 0xFF1D4350, 0xFF0F1820)
private val Gold = colors(0xFF33265A, 0xFFB04F5A, 0xFFFFB25E, 0xFF7A3A4C, 0xFF45253F, 0xFF15111D)
private val Dusk = colors(0xFF1D1A35, 0xFF5B3357, 0xFFE06A4A, 0xFF6A3450, 0xFF3A2340, 0xFF14121F)

internal fun share(x: Float) = x.coerceIn(0f, 1f)

/** Smoothly from one to the other: slow at both ends. */
private fun ease(x: Float) = share(x).let { it * it * (3 - 2 * it) }

/** The colours of a moment: each part of the day turns into the next. */
fun skyColors(time: SkyTime): SkyColors {
    val sr = time.sunrise
    val ss = time.sunset
    val at = floatArrayOf(sr - SkyTime.BEFORE_DAWN, sr - 0.1f, sr + 1.5f, ss - 1.6f, ss - 0.3f, ss + 0.6f, ss + 1.8f)
    // On the shortest days one part would begin before the last had: it then begins with it.
    for (i in 1..at.lastIndex) at[i] = maxOf(at[i], at[i - 1])
    val t = time.since
    val i = at.indexOfLast { it <= t }.coerceAtLeast(0)
    if (i >= at.lastIndex) return Night
    val length = at[i + 1] - at[i]
    return mix(PARTS[i], PARTS[i + 1], if (length <= 0f) 1f else ease((t - at[i]) / length))
}

private val PARTS = listOf(Night, Dawn, Day, Day, Gold, Dusk, Night)

private fun mix(a: SkyColors, b: SkyColors, k: Float) = SkyColors(
    lerp(a.top, b.top, k), lerp(a.middle, b.middle, k), lerp(a.low, b.low, k), lerp(a.far, b.far, k), lerp(a.mid, b.mid, k), lerp(a.ground, b.ground, k),
)

private val Snow = Color(0xFFEBF0F8)

/** The same colours under clouds, rain or snow: greyer, and with snow the hills are white. The ground stays. */
internal fun SkyColors.under(weather: SkyWeather, dark: Float): SkyColors {
    if (weather == SkyWeather.CLEAR) return this
    val much = if (weather == SkyWeather.CLOUDS) 0.3f else 0.55f
    fun grey(c: Color): Color {
        val l = c.red * 0.3f + c.green * 0.6f + c.blue * 0.1f
        return lerp(c, Color(share(l * 0.92f), share(l * 0.97f), share(l * 1.08f)), much)
    }
    val greyed = copy(top = grey(top), middle = grey(middle), low = grey(low), far = grey(far), mid = grey(mid))
    if (weather != SkyWeather.SNOW) return greyed
    val lit = 1 - dark * 0.5f
    return greyed.copy(far = lerp(greyed.far, Snow, 0.5f * lit), mid = lerp(greyed.mid, Snow, 0.32f * lit))
}

/** How high something on its way over the horizon stands, 0 to 1: [along] from rising to setting. */
internal fun arc(along: Float) = sin(PI.toFloat() * along.coerceIn(-0.3f, 1.3f))

/** A smooth line through evenly spread [values], read at [u] from 0 to 1: it never goes beyond the values themselves. */
fun smoothThrough(values: List<Float>, u: Float): Float {
    if (values.isEmpty()) return 0f
    if (values.size == 1) return values[0]
    val k = u.coerceIn(0f, 1f) * (values.size - 1)
    val i = k.toInt().coerceAtMost(values.size - 2)
    val f = (1 - kotlin.math.cos((k - i) * PI.toFloat())) / 2
    return values[i] + (values[i + 1] - values[i]) * f
}
