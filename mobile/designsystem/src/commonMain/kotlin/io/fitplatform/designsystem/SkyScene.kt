package io.fitplatform.designsystem

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** How high a row of hills stands over the bottom of the picture, in dp, [x] dp from its left where it is [width] wide. */
fun interface Ridge {
    fun at(x: Float, width: Float): Float
}

/** The rows of hills of a page, and where its sun goes. The nearest is the page's own ground, so the page grows out of it. */
@Immutable
data class SkyHills(
    val far: Ridge,
    val mid: Ridge,
    val near: Ridge,
    val pines: Boolean = true,
    /** Something the middle hills are made of, such as a VO2max level: they take some of its colour. */
    val midColor: Color? = null,
    /** Where the sun rises and sets, over the bottom, and how much higher it stands at noon. */
    val horizon: Dp = 70.dp,
    val sunHeight: Dp = 84.dp,
    val sunRadius: Dp = 27.dp,
    /** How far from the sides the sun stays. */
    val margin: Dp = 46.dp,
) {
    companion object {
        /** The hills of a page that has none of its own, [size] of their full height. */
        fun plain(size: Float = 1f) = SkyHills(
            far = { x, _ -> size * (92 + 24 * sin(x / 62 + 0.4f) + 9 * sin(x / 21)) },
            mid = { x, _ -> size * (56 + 20 * sin(x / 74 + 2.2f) + 5 * sin(x / 19 + 1)) },
            near = { x, _ -> size * (34 + 15 * sin(x / 80 + 4.4f)) },
            horizon = 70.dp * size, sunHeight = 84.dp * size, sunRadius = 17.dp + 10.dp * size,
        )

        /** Behind hills of the page's own: low ones, [lift] dp over the bottom. */
        fun behind(near: Ridge, lift: Float) = SkyHills(
            far = { x, _ -> lift + 40 + 20 * sin(x / 62 + 0.4f) + 8 * sin(x / 21) },
            mid = { x, _ -> lift + 8 + 18 * sin(x / 74 + 2.2f) + 5 * sin(x / 19 + 1) },
            near = near, pines = false, horizon = (lift + 34).dp, sunHeight = 54.dp, sunRadius = 23.dp,
        )
    }
}

/** A line along a row of hills, from [from] to [to] of the width. */
@Immutable
data class SkyLine(val color: Color, val from: Float = 0f, val to: Float = 1f, val onMid: Boolean = false, val dotted: Boolean = false, val below: Dp = 0.dp, val width: Dp = 4.dp)

/** A spot on a row of hills, at [at] of the width. [pulse] is for today. */
@Immutable
data class SkyDot(val at: Float, val radius: Dp, val color: Color, val onMid: Boolean = false, val below: Dp = 0.dp, val pulse: Boolean = false)

/** Someone running along the nearest hills, again and again, with a lamp at night. */
@Immutable
data class SkyRunner(val from: Float = -0.08f, val to: Float = 1.08f, val perSecond: Dp = 14.dp, val radius: Dp = 6.dp, val color: Color = FitColors.Accent, val below: Dp = 0.dp, val lamp: Boolean = true)

val TrailColor = Color(0xBFFFD9A8)
private val SunColor = Color(0xFFFFE0B2)
private val MoonColor = Color(0xFFEEECFA)
private val LampColor = Color(0xFFFFE2AA)
private val RainColor = Color(0x80D2DCF0)

/**
 * The sky at [time] over a page's hills: the sun or the moon where they are, stars at night, clouds, rain or snow, and
 * whatever the page puts on its hills. It is decoration: what it shows is always written on the page too.
 *
 * Shapes and brushes are made once for a size and a moment. While [living], only drawing happens again, about thirty
 * times a second, and nothing is composed or laid out; scrolled out of view or in the background, not even that.
 */
@Composable
fun SkyScene(
    hills: SkyHills,
    modifier: Modifier = Modifier,
    time: SkyTime = LocalSky.current.time,
    weather: SkyWeather = LocalSky.current.weather,
    living: Boolean = LocalSky.current.living,
    lines: List<SkyLine> = emptyList(),
    dots: List<SkyDot> = emptyList(),
    runner: SkyRunner? = null,
    /** Words stand on the left of the sky, down to here over the bottom: no star next to them, which would read as a full stop. */
    wordsDownTo: Dp? = null,
) {
    val seconds = skySeconds(living)
    Spacer(
        modifier.clipToBounds().drawWithCache {
            val dp = density
            val w = size.width / dp
            val h = size.height / dp
            val dark = time.dark
            val plain = skyColors(time)
            val c = plain.under(weather, dark)
            // The page's own ground, whatever moment the picture is of, so there is no edge between them.
            val ground = FitColors.Ground
            val sky = Brush.verticalGradient(0f to c.top, 0.52f to c.middle, 0.9f to c.low)
            val midColor = if (hills.midColor != null) lerp(c.mid, hills.midColor, 0.4f) else c.mid
            val far = filled(hills.far, w, h, dp)
            val mid = filled(hills.mid, w, h, dp)
            val near = filled(hills.near, w, h, dp)
            val pines = if (hills.pines) pines(hills.mid, w, h, dp) else null
            val pineColor = lerp(midColor, ground, 0.55f)
            val drawn = lines.map { l -> l to along(if (l.onMid) hills.mid else hills.near, l, w, h, dp) }
            val round = Stroke(4 * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val clear = weather == SkyWeather.CLEAR
            val stars = if (wordsDownTo == null) STARS else STARS.filter { it.x > 0.74f || it.y * 0.7f * h > h - wordsDownTo.value }
            val beam = Brush.horizontalGradient(0f to LampColor, 1f to Color.Transparent, startX = 0f, endX = 58 * dp)
            val starry = if (clear) dark else dark * 0.15f
            val sunAlong = time.sun
            val sun = Offset((hills.margin.value + sunAlong * (w - 2 * hills.margin.value)) * dp, (h - hills.horizon.value - arc(sunAlong) * hills.sunHeight.value) * dp)
            val sunShows = (clear || weather == SkyWeather.CLOUDS) && sunAlong in -0.3f..1.3f
            val moonAt = time.moon?.let { k -> Offset((hills.margin.value + 14 + k * (w - 2 * hills.margin.value - 28)) * dp, (h - hills.horizon.value - arc(k) * hills.sunHeight.value) * dp) }
            val moonRadius = hills.sunRadius.toPx() * 0.7f
            val moonShape = moonPath(time.moonAge, moonRadius)
            val moonAlpha = if (clear) dark else dark * 0.4f
            val cloudColor = lerp(c.middle, Snow, 0.3f).copy(alpha = 0.55f)
            val lampPath = Path().apply {
                lineTo(58 * dp, -13 * dp)
                lineTo(58 * dp, 11 * dp)
                close()
            }
            onDrawBehind {
                val n = seconds.floatValue
                drawRect(sky)
                if (starry > 0f) for (s in stars) drawCircle(Snow, s.size * dp, Offset(s.x * size.width, s.y * size.height * 0.7f), alpha = share(starry * (0.45f + 0.4f * sin(n * 1.3f + s.turn))))
                if (sunShows) drawCircle(SunColor, hills.sunRadius.toPx(), sun)
                if (moonAt != null && moonAlpha > 0f) {
                    drawCircle(MoonColor, moonRadius, moonAt, alpha = 0.12f * moonAlpha)
                    drawContext.transform.translate(moonAt.x, moonAt.y)
                    drawPath(moonShape, MoonColor, alpha = moonAlpha)
                    drawContext.transform.translate(-moonAt.x, -moonAt.y)
                }
                if (!clear) for (p in PUFFS) cloud(((p.x + n * 0.004f * p.size) % 1.3f) * w * 1.1f - 90, p.y * h * 0.6f + 16, p.size, cloudColor)
                drawPath(far, c.far)
                drawPath(mid, midColor)
                if (pines != null) drawPath(pines, pineColor)
                drawPath(near, ground)
                for ((line, path) in drawn) {
                    drawPath(path, line.color, style = if (line.dotted) Stroke(2.4f * dp, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.5f * dp, 7 * dp))) else if (line.width == 4.dp) round else Stroke(line.width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                for (d in dots) {
                    val x = d.at * w
                    val at = Offset(x * dp, (h - (if (d.onMid) hills.mid else hills.near).at(x, w) + d.below.value) * dp)
                    if (d.pulse) drawCircle(d.color, d.radius.toPx() + (3 + 3 * sin(n * 2.4f)) * dp, at, alpha = 0.25f)
                    drawCircle(d.color, d.radius.toPx(), at)
                }
                if (runner != null) {
                    val length = (runner.to - runner.from) * w
                    val x = runner.from * w + (n * runner.perSecond.value) % length
                    val at = Offset(x * dp, (h - hills.near.at(x, w) + runner.below.value) * dp)
                    if (runner.lamp && dark > 0.2f) {
                        drawContext.transform.translate(at.x, at.y)
                        drawPath(lampPath, beam, alpha = 0.5f * dark)
                        drawContext.transform.translate(-at.x, -at.y)
                    }
                    drawCircle(runner.color, runner.radius.toPx(), at)
                }
                when (weather) {
                    SkyWeather.RAIN -> for (d in DROPS) {
                        val y = ((d.y + n * 1.15f * d.size) % 1.05f) * h
                        val x = (((d.x - n * 0.05f * d.size) % 1f + 1f) % 1f) * w
                        drawLine(RainColor, Offset(x * dp, y * dp), Offset((x - 2.5f) * dp, (y + 13 * d.size) * dp), 1.4f * dp)
                    }
                    SkyWeather.SNOW -> for (d in DROPS) {
                        val x = (((d.x + sin(n * 0.6f + d.y * 9) * 0.02f) % 1f + 1f) % 1f) * w
                        drawCircle(Color.White, (1.1f + d.size * 1.2f) * dp, Offset(x * dp, ((d.y + n * 0.09f * d.size) % 1.03f) * h * dp), alpha = 0.85f)
                    }
                    else -> Unit
                }
            }
        },
    )
}

/** The seconds a sky has been moving, or a good moment to stand still at. */
@Composable
private fun skySeconds(living: Boolean): FloatState {
    val seconds = remember { mutableFloatStateOf(STILL) }
    if (living) {
        LaunchedEffect(Unit) {
            // Someone who has turned animations off on the phone gets the still one.
            if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
            var last = 0L
            while (true) {
                withInfiniteAnimationFrameNanos { now ->
                    // After a pause it goes on from where it was.
                    if (last != 0L) seconds.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                }
                // Every other frame at 60 Hz: what is here moves slowly, and the battery notices.
                delay(FRAME_GAP_MS)
            }
        }
    }
    return seconds
}

private const val STILL = 12f
private const val FRAME_GAP_MS = 20L

private class Speck(val x: Float, val y: Float, val size: Float, val turn: Float = 0f)

private val STARS = Random(7).let { r -> List(60) { Speck(r.nextFloat(), r.nextFloat(), 0.5f + r.nextFloat() * 1.1f, r.nextFloat() * 6) } }
private val DROPS = Random(8).let { r -> List(80) { Speck(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 0.6f) } }
private val PUFFS = Random(9).let { r -> List(5) { i -> Speck(i / 5f + r.nextFloat() * 0.1f, 0.12f + r.nextFloat() * 0.5f, 0.7f + r.nextFloat() * 0.7f) } }

/** The color snow and stars share. */
private val Snow = Color(0xFFEBF0F8)

private const val STEP = 3f

private fun filled(ridge: Ridge, w: Float, h: Float, dp: Float) = Path().apply {
    moveTo(0f, h * dp)
    var x = 0f
    while (x < w + STEP) {
        lineTo(x * dp, (h - ridge.at(x, w)) * dp)
        x += STEP
    }
    lineTo((w + STEP) * dp, h * dp)
    close()
}

private fun along(ridge: Ridge, line: SkyLine, w: Float, h: Float, dp: Float) = Path().apply {
    var x = line.from * w
    val end = line.to * w
    moveTo(x * dp, (h - ridge.at(x, w) + line.below.value) * dp)
    while (x < end) {
        x = minOf(x + STEP, end)
        lineTo(x * dp, (h - ridge.at(x, w) + line.below.value) * dp)
    }
}

private fun pines(ridge: Ridge, w: Float, h: Float, dp: Float) = Path().apply {
    var i = 0
    while (true) {
        val x = 8f + i * 31 + (i % 3) * 7
        if (x > w) break
        val s = 0.6f + 0.25f * (i % 3)
        val y = h - ridge.at(x, w)
        moveTo(x * dp, (y - 26 * s) * dp)
        lineTo((x + 8 * s) * dp, (y + 3) * dp)
        lineTo((x - 8 * s) * dp, (y + 3) * dp)
        close()
        i++
    }
}

/** The lit part of the moon around the origin, as it really is that night; left and right swap as it wanes. */
private fun moonPath(age: Float, r: Float) = Path().apply {
    val waning = age > 0.5f
    val p = if (waning) 1 - age else age
    val k = cos(2 * PI.toFloat() * p)
    val circle = Rect(Offset.Zero, r)
    val inner = Rect(-abs(k) * r, -r, abs(k) * r, r)
    // The lit edge first, then back along the line between light and dark.
    arcTo(circle, -90f, if (waning) -180f else 180f, true)
    val back = if (k > 0) -180f else 180f
    arcTo(inner, 90f, if (waning) -back else back, false)
    close()
}

private fun DrawScope.cloud(x: Float, y: Float, s: Float, color: Color) {
    val dp = density
    drawRoundRect(color, Offset(x * dp, y * dp), Size(92 * s * dp, 20 * s * dp), CornerRadius(10 * s * dp))
    drawRoundRect(color, Offset((x + 20 * s) * dp, (y - 13 * s) * dp), Size(46 * s * dp, 30 * s * dp), CornerRadius(15 * s * dp))
}
