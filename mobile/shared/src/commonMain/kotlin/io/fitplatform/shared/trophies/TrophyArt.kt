package io.fitplatform.shared.trophies

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import io.fitplatform.designsystem.FitColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** The outline of a badge: distances are round, days have a wavy edge, habits six sides, totals five. */
internal enum class BadgeShape { ROUND, WAVY, SIX, FIVE }

/** Characters on a badge: how high they stand (0 at the top, 100 at the foot), how large, and their colour. */
internal class BadgeMark(val text: String, val y: Float, val size: Float, val color: Color)

/** A trophy's badge: its outline, what it is painted on, a small picture, and characters over it. */
internal class BadgeArt(val shape: BadgeShape, val ground: Color, val mark: BadgeMark? = null, val picture: Brush100.() -> Unit)

private val Cream = Color(0xFFFFF3DC)
private val Ink = Color(0xFF1B1830)
private val Navy = Color(0xFF27305A)
private val Sky = Color(0xFF4FA3E0)
private val Blue = Color(0xFF3B5BA5)
private val Teal = Color(0xFF2A9D97)
private val DeepTeal = Color(0xFF17646A)
private val Leaf = Color(0xFF55B06A)
private val Pine = Color(0xFF2E7D55)
private val Gold = Color(0xFFFFC857)
private val Orange = Color(0xFFFF8A4F)
private val Red = Color(0xFFE2504B)
private val Pink = Color(0xFFFF9EB5)
private val Berry = Color(0xFFB8406B)
private val Brown = Color(0xFF7A4A32)
private val Plum = Color(0xFF3A2340)

/** Paints on a badge a hundred units wide and high, whatever its size; [tint] greys the colours of one not earned yet. */
internal class Brush100(private val scope: DrawScope, private val tint: (Color) -> Color) {
    private val u = scope.size.minDimension / 100f

    fun circle(x: Float, y: Float, r: Float, color: Color) = scope.drawCircle(tint(color), r * u, Offset(x * u, y * u))

    fun ring(x: Float, y: Float, r: Float, width: Float, color: Color, from: Float = 0f, sweep: Float = 360f) = scope.drawArc(
        tint(color), from, sweep, false, Offset((x - r) * u, (y - r) * u), Size(2 * r * u, 2 * r * u), style = Stroke(width * u, cap = StrokeCap.Round),
    )

    fun oval(x: Float, y: Float, w: Float, h: Float, color: Color) = scope.drawOval(tint(color), Offset(x * u, y * u), Size(w * u, h * u))

    fun box(x: Float, y: Float, w: Float, h: Float, color: Color, round: Float = 0f) =
        scope.drawRoundRect(tint(color), Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(round * u))

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Color) =
        scope.drawLine(tint(color), Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), width * u, StrokeCap.Round)

    /** The points one after another, x then y, closed. */
    fun shape(color: Color, vararg p: Float) = path(color) {
        moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
        close()
    }

    /** A shape drawn in hundredths. */
    fun path(color: Color, draw: Pen.() -> Unit) = scope.drawPath(Path().also { Pen(it, u).draw() }, tint(color))

    /** Strokes all round a point, from [from] to [to] away from it. */
    fun rays(x: Float, y: Float, count: Int, from: Float, to: Float, width: Float, color: Color, turn: Float = 0f) = repeat(count) { i ->
        val a = 2 * PI.toFloat() * i / count + turn
        line(x + cos(a) * from, y + sin(a) * from, x + cos(a) * to, y + sin(a) * to, width, color)
    }

    class Pen(private val path: Path, private val u: Float) {
        fun moveTo(x: Float, y: Float) = path.moveTo(x * u, y * u)
        fun lineTo(x: Float, y: Float) = path.lineTo(x * u, y * u)
        fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = path.cubicTo(x1 * u, y1 * u, x2 * u, y2 * u, x * u, y * u)
        fun close() = path.close()
    }
}

/** Hills at the foot with a way over them and a flag at its end, for a distance. */
private fun Brush100.course(far: Color, near: Color, flag: Color) {
    path(far) { moveTo(0f, 72f); curveTo(20f, 52f, 34f, 58f, 52f, 70f); curveTo(68f, 56f, 84f, 56f, 100f, 66f); lineTo(100f, 100f); lineTo(0f, 100f); close() }
    path(near) { moveTo(0f, 86f); curveTo(28f, 70f, 50f, 92f, 100f, 72f); lineTo(100f, 100f); lineTo(0f, 100f); close() }
    line(72f, 78f, 72f, 60f, 2.4f, Cream)
    shape(flag, 72f, 59f, 84f, 63.5f, 72f, 68f)
}

private fun Brush100.shoe(color: Color, sole: Color) {
    path(color) {
        moveTo(22f, 30f); curveTo(27f, 35f, 35f, 34f, 38f, 27f); lineTo(46f, 25f); curveTo(52f, 37f, 62f, 40f, 74f, 42f)
        curveTo(81f, 43f, 82f, 48f, 81f, 52f); lineTo(20f, 52f); curveTo(18f, 44f, 19f, 36f, 22f, 30f); close()
    }
    box(18f, 51f, 65f, 7f, sole, 3.5f)
    line(48f, 31f, 43f, 34f, 2.4f, sole)
    line(53f, 36f, 48f, 39f, 2.4f, sole)
    line(26f, 46f, 40f, 42f, 3f, sole)
}

private fun Brush100.star(x: Float, y: Float, r: Float, color: Color) = path(color) {
    repeat(10) { i ->
        val a = PI.toFloat() * i / 5 - PI.toFloat() / 2
        val d = if (i % 2 == 0) r else r * 0.45f
        if (i == 0) moveTo(x + cos(a) * d, y + sin(a) * d) else lineTo(x + cos(a) * d, y + sin(a) * d)
    }
    close()
}

private fun Brush100.heart(x: Float, y: Float, s: Float, color: Color) = path(color) {
    moveTo(x, y + 24 * s)
    curveTo(x - 40 * s, y - 2 * s, x - 22 * s, y - 32 * s, x, y - 12 * s)
    curveTo(x + 22 * s, y - 32 * s, x + 40 * s, y - 2 * s, x, y + 24 * s)
    close()
}

/** What each trophy's badge looks like. */
internal object TrophyArt {
    private val art = TrophyKind.entries.associateWith(::paint)

    fun of(kind: TrophyKind): BadgeArt = art.getValue(kind)

    private fun paint(kind: TrophyKind): BadgeArt = when (kind) {
        TrophyKind.FIVE_K -> BadgeArt(BadgeShape.ROUND, Sky, BadgeMark("5K", 36f, 30f, Ink)) { course(Leaf, Pine, Orange) }
        TrophyKind.TEN_K -> BadgeArt(BadgeShape.ROUND, Teal, BadgeMark("10K", 36f, 27f, Ink)) { course(DeepTeal, Navy, Gold) }
        TrophyKind.HALF -> BadgeArt(BadgeShape.ROUND, Orange, BadgeMark("21.1", 36f, 25f, Ink)) { course(Red, Plum, Gold) }
        TrophyKind.THIRTY_K -> BadgeArt(BadgeShape.ROUND, Berry, BadgeMark("30K", 36f, 27f, Cream)) { course(Color(0xFF7E2A55), Plum, Gold) }
        TrophyKind.MARATHON -> BadgeArt(BadgeShape.ROUND, Gold, BadgeMark("42.2", 36f, 25f, Ink)) { course(Orange, Brown, Red) }
        TrophyKind.TWO_HOURS -> BadgeArt(BadgeShape.ROUND, Blue) {
            circle(50f, 50f, 31f, Cream)
            rays(50f, 50f, 12, 25f, 27.5f, 2.2f, Navy)
            line(50f, 50f, 50f, 29f, 4f, Navy)
            line(50f, 50f, 63f, 42.5f, 5f, Orange)
            circle(50f, 50f, 4f, Navy)
        }
        TrophyKind.CLIMB -> BadgeArt(BadgeShape.ROUND, Color(0xFFFFB57A)) {
            circle(70f, 34f, 10f, Cream)
            shape(Teal, 0f, 88f, 30f, 44f, 62f, 88f)
            shape(DeepTeal, 24f, 100f, 60f, 38f, 100f, 100f)
            line(60f, 38f, 60f, 20f, 2.6f, Ink)
            shape(Red, 60f, 19f, 74f, 24f, 60f, 29f)
        }
        TrophyKind.EVEREST -> BadgeArt(BadgeShape.FIVE, Sky) {
            circle(26f, 34f, 9f, Gold)
            shape(Color(0xFF6F86B8), 42f, 92f, 74f, 44f, 108f, 92f)
            shape(Blue, -6f, 96f, 46f, 22f, 92f, 96f)
            shape(Color.White, 46f, 22f, 32.5f, 41f, 39f, 46f, 45f, 40f, 51f, 47f, 58f, 41f)
            shape(Color.White, 74f, 44f, 66f, 56f, 73f, 60f, 79f, 54f, 82f, 56f)
        }
        TrophyKind.EARLY_BIRD -> BadgeArt(BadgeShape.WAVY, Color(0xFFFF9E7A)) {
            rays(50f, 66f, 14, 29f, 38f, 3.4f, Cream)
            circle(50f, 66f, 23f, Gold)
            path(Plum) { moveTo(0f, 72f); curveTo(30f, 60f, 60f, 74f, 100f, 64f); lineTo(100f, 100f); lineTo(0f, 100f); close() }
            path(Ink) { moveTo(22f, 30f); curveTo(28f, 23f, 33f, 24f, 36f, 31f); curveTo(39f, 24f, 44f, 23f, 50f, 30f); curveTo(44f, 27f, 39f, 29f, 36f, 36f); curveTo(33f, 29f, 28f, 27f, 22f, 30f); close() }
        }
        TrophyKind.LUNCH -> BadgeArt(BadgeShape.WAVY, Sky) {
            rays(50f, 45f, 12, 24f, 32f, 4f, Gold)
            circle(50f, 45f, 19f, Gold)
            box(24f, 62f, 52f, 15f, Cream, 7.5f)
            circle(42f, 61f, 10f, Cream)
            circle(57f, 59f, 12f, Cream)
        }
        TrophyKind.NIGHT_OWL -> BadgeArt(BadgeShape.WAVY, Navy) {
            circle(76f, 25f, 8f, Cream)
            circle(20f, 34f, 1.6f, Cream)
            circle(30f, 20f, 1.4f, Cream)
            shape(Brown, 28f, 26f, 44f, 36f, 30f, 46f)
            shape(Brown, 72f, 26f, 56f, 36f, 70f, 46f)
            oval(26f, 30f, 48f, 56f, Brown)
            oval(36f, 56f, 28f, 28f, Color(0xFFD9A26E))
            circle(40f, 47f, 11f, Cream)
            circle(60f, 47f, 11f, Cream)
            circle(41.5f, 47f, 5.5f, Ink)
            circle(58.5f, 47f, 5.5f, Ink)
            shape(Orange, 46f, 54f, 54f, 54f, 50f, 62f)
        }
        TrophyKind.NEW_YEAR -> BadgeArt(BadgeShape.WAVY, Color(0xFF2B2F6B)) {
            line(36f, 60f, 44f, 90f, 1.8f, Gold)
            line(66f, 50f, 56f, 90f, 1.8f, Pink)
            rays(36f, 46f, 12, 5f, 17f, 3f, Gold)
            rays(67f, 36f, 10, 4f, 14f, 3f, Pink, 0.3f)
            rays(68f, 70f, 8, 3f, 9f, 2.4f, Sky)
            rays(36f, 46f, 12, 21f, 22f, 2.4f, Orange, 0.26f)
        }
        TrophyKind.VALENTINE -> BadgeArt(BadgeShape.WAVY, Pink) {
            heart(50f, 52f, 1.05f, Red)
            heart(76f, 26f, 0.3f, Cream)
            heart(24f, 74f, 0.24f, Cream)
            line(33f, 41f, 37f, 37f, 4f, Cream)
        }
        TrophyKind.LONGEST_DAY -> BadgeArt(BadgeShape.WAVY, Color(0xFFFFB25E)) {
            rays(50f, 54f, 16, 25f, 35f, 3f, Cream)
            circle(50f, 54f, 20f, Red)
            box(0f, 58f, 100f, 42f, Teal)
            line(28f, 67f, 44f, 67f, 3f, Cream)
            line(54f, 67f, 70f, 67f, 3f, Cream)
            line(38f, 76f, 62f, 76f, 3f, Cream)
            line(46f, 85f, 56f, 85f, 3f, Cream)
        }
        TrophyKind.HALLOWEEN -> BadgeArt(BadgeShape.WAVY, Color(0xFF4A2D55)) {
            circle(74f, 26f, 11f, Gold)
            box(47f, 26f, 7f, 14f, Pine, 3f)
            oval(18f, 36f, 34f, 46f, Color(0xFFE8703A))
            oval(48f, 36f, 34f, 46f, Color(0xFFE8703A))
            oval(31f, 35f, 38f, 48f, Orange)
            shape(Ink, 34f, 56f, 45f, 56f, 39.5f, 46f)
            shape(Ink, 55f, 56f, 66f, 56f, 60.5f, 46f)
            shape(Ink, 32f, 64f, 40f, 67f, 44f, 64f, 50f, 68f, 56f, 64f, 60f, 67f, 68f, 64f, 60f, 75f, 40f, 75f)
        }
        TrophyKind.CHRISTMAS -> BadgeArt(BadgeShape.WAVY, Red) {
            box(46f, 76f, 8f, 10f, Brown)
            shape(Pine, 24f, 78f, 50f, 48f, 76f, 78f)
            shape(Leaf, 29f, 61f, 50f, 36f, 71f, 61f)
            shape(Pine, 34f, 45f, 50f, 24f, 66f, 45f)
            star(50f, 22f, 9f, Gold)
            circle(42f, 55f, 3.4f, Gold)
            circle(58f, 56f, 3.4f, Pink)
            circle(38f, 72f, 3.4f, Pink)
            circle(51f, 69f, 3.4f, Cream)
            circle(64f, 73f, 3.4f, Gold)
        }
        TrophyKind.FRIDAY_13 -> BadgeArt(BadgeShape.WAVY, Color(0xFFF2B35E)) {
            shape(Ink, 26f, 22f, 48f, 38f, 27f, 52f)
            shape(Ink, 74f, 22f, 52f, 38f, 73f, 52f)
            oval(24f, 32f, 52f, 48f, Ink)
            oval(33f, 47f, 13f, 14f, Leaf)
            oval(54f, 47f, 13f, 14f, Leaf)
            oval(37.6f, 47.5f, 4f, 13f, Ink)
            oval(58.4f, 47.5f, 4f, 13f, Ink)
            shape(Pink, 46.5f, 63f, 53.5f, 63f, 50f, 67f)
            line(18f, 62f, 34f, 65f, 1.4f, Cream)
            line(18f, 70f, 34f, 68f, 1.4f, Cream)
            line(82f, 62f, 66f, 65f, 1.4f, Cream)
            line(82f, 70f, 66f, 68f, 1.4f, Cream)
        }
        TrophyKind.WEEKEND -> BadgeArt(BadgeShape.SIX, Leaf) {
            listOf(20f, 52f).forEach { x ->
                box(x, 32f, 28f, 36f, Cream, 6f)
                box(x, 32f, 28f, 11f, Orange, 5f)
                line(x + 8f, 55f, x + 12.5f, 60f, 3.6f, Pine)
                line(x + 12.5f, 60f, x + 20f, 50f, 3.6f, Pine)
            }
        }
        TrophyKind.DOUBLE -> BadgeArt(BadgeShape.SIX, Sky) {
            shape(Navy, 58f, 0f, 100f, 0f, 100f, 100f, 42f, 100f)
            circle(30f, 48f, 14f, Gold)
            rays(30f, 48f, 10, 17f, 21f, 2.6f, Gold)
            circle(71f, 48f, 14f, Cream)
            circle(77f, 43f, 12f, Navy)
            circle(60f, 74f, 1.6f, Cream)
            circle(84f, 66f, 1.6f, Cream)
        }
        TrophyKind.DAYS_7 -> BadgeArt(BadgeShape.SIX, Color(0xFF5A2440), BadgeMark("7", 64f, 27f, Ink)) {
            path(Orange) {
                moveTo(52f, 14f); curveTo(56f, 30f, 78f, 40f, 78f, 62f); curveTo(78f, 78f, 66f, 88f, 50f, 88f)
                curveTo(34f, 88f, 22f, 78f, 22f, 62f); curveTo(22f, 50f, 30f, 44f, 33f, 34f); curveTo(38f, 38f, 40f, 42f, 41f, 46f); curveTo(48f, 38f, 53f, 28f, 52f, 14f); close()
            }
            path(Gold) {
                moveTo(51f, 42f); curveTo(54f, 50f, 68f, 54f, 68f, 67f); curveTo(68f, 78f, 60f, 83f, 50f, 83f)
                curveTo(40f, 83f, 32f, 77f, 32f, 67f); curveTo(32f, 58f, 47f, 54f, 51f, 42f); close()
            }
        }
        TrophyKind.WEEKS_12 -> BadgeArt(BadgeShape.SIX, Teal, BadgeMark("12", 59f, 27f, Ink)) {
            box(25f, 28f, 50f, 48f, Cream, 8f)
            box(25f, 28f, 50f, 15f, Red, 7f)
            line(37f, 23f, 37f, 33f, 4f, Navy)
            line(63f, 23f, 63f, 33f, 4f, Navy)
        }
        TrophyKind.WEEKS_52 -> BadgeArt(BadgeShape.SIX, Berry, BadgeMark("52", 71f, 25f, Cream)) {
            shape(Gold, 24f, 54f, 20f, 26f, 36f, 38f, 50f, 20f, 64f, 38f, 80f, 26f, 76f, 54f)
            circle(20f, 25f, 4f, Orange)
            circle(50f, 19f, 4f, Orange)
            circle(80f, 25f, 4f, Orange)
            circle(50f, 45f, 4f, Red)
            circle(35f, 47f, 3f, Sky)
            circle(65f, 47f, 3f, Sky)
        }
        TrophyKind.MONTHS_12 -> BadgeArt(BadgeShape.SIX, Cream) {
            MONTHS.forEachIndexed { i, color ->
                val a = 2 * PI.toFloat() * i / 12 - PI.toFloat() / 2
                circle(50f + cos(a) * 26f, 50f + sin(a) * 26f, 8.2f, color)
            }
            circle(50f, 50f, 11f, Orange)
        }
        TrophyKind.MONTH_100 -> BadgeArt(BadgeShape.FIVE, Orange, BadgeMark("100", 38f, 27f, Ink)) { bars(Plum, Cream) }
        TrophyKind.MONTH_200 -> BadgeArt(BadgeShape.FIVE, Berry, BadgeMark("200", 38f, 27f, Cream)) { bars(Pink, Gold) }
        TrophyKind.YEAR_1000 -> BadgeArt(BadgeShape.FIVE, Blue, BadgeMark("1000", 48f, 21f, Cream)) {
            LAUREL.forEach { (x, y) ->
                oval(x - 4.4f, y - 4.4f, 8.8f, 8.8f, Gold)
                oval(100 - x - 4.4f, y - 4.4f, 8.8f, 8.8f, Gold)
            }
            star(50f, 74f, 8f, Orange)
        }
        TrophyKind.TOTAL_5000 -> BadgeArt(BadgeShape.FIVE, Navy) {
            circle(50f, 52f, 27f, Sky)
            path(Leaf) { moveTo(30f, 42f); curveTo(34f, 30f, 46f, 27f, 52f, 32f); curveTo(56f, 40f, 44f, 42f, 46f, 50f); curveTo(40f, 56f, 34f, 50f, 30f, 42f); close() }
            path(Leaf) { moveTo(56f, 52f); curveTo(64f, 46f, 72f, 50f, 74f, 56f); curveTo(70f, 68f, 62f, 74f, 58f, 70f); curveTo(58f, 64f, 52f, 60f, 56f, 52f); close() }
            path(Leaf) { moveTo(38f, 64f); curveTo(44f, 62f, 48f, 68f, 46f, 75f); curveTo(41f, 73f, 37f, 70f, 38f, 64f); close() }
            ring(50f, 52f, 35f, 2.4f, Orange, 200f, 250f)
            circle(50f + 35f * cos(1.57f), 52f + 35f * sin(1.57f), 4.6f, Orange)
        }
        TrophyKind.RUNS_10 -> BadgeArt(BadgeShape.FIVE, Sky, BadgeMark("10", 73f, 22f, Ink)) { shoe(Cream, Navy) }
        TrophyKind.RUNS_100 -> BadgeArt(BadgeShape.FIVE, Gold, BadgeMark("100", 73f, 22f, Ink)) { shoe(Red, Cream) }
        TrophyKind.RUNS_500 -> BadgeArt(BadgeShape.FIVE, Plum, BadgeMark("500", 73f, 22f, Gold)) { shoe(Gold, Orange) }
        TrophyKind.COMEBACK -> BadgeArt(BadgeShape.SIX, Color(0xFFFFD9A8)) {
            path(Brown) { moveTo(0f, 76f); curveTo(30f, 66f, 70f, 66f, 100f, 76f); lineTo(100f, 100f); lineTo(0f, 100f); close() }
            line(50f, 71f, 50f, 40f, 4.4f, Pine)
            path(Leaf) { moveTo(50f, 50f); curveTo(28f, 52f, 22f, 38f, 22f, 28f); curveTo(40f, 27f, 50f, 34f, 50f, 50f); close() }
            path(Pine) { moveTo(50f, 42f); curveTo(50f, 26f, 62f, 20f, 78f, 22f); curveTo(78f, 36f, 68f, 45f, 50f, 42f); close() }
        }
        TrophyKind.PLACES_5 -> BadgeArt(BadgeShape.SIX, Color(0xFF7CC08A)) {
            shape(Sky, 0f, 58f, 34f, 70f, 60f, 100f, 0f, 100f)
            shape(Cream, 0f, 34f, 100f, 14f, 100f, 21f, 0f, 41f)
            shape(Cream, 66f, 0f, 73f, 0f, 92f, 100f, 85f, 100f)
            path(Red) { moveTo(50f, 82f); curveTo(40f, 64f, 30f, 58f, 30f, 44f); curveTo(30f, 18f, 70f, 18f, 70f, 44f); curveTo(70f, 58f, 60f, 64f, 50f, 82f); close() }
            circle(50f, 44f, 8.5f, Cream)
        }
        // A new way through the grid of streets.
        TrophyKind.NEW_5K -> BadgeArt(BadgeShape.ROUND, Navy) {
            grid(Blue)
            line(26f, 78f, 26f, 58f, 6f, Orange)
            line(26f, 58f, 50f, 58f, 6f, Orange)
            line(50f, 58f, 50f, 34f, 6f, Orange)
            line(50f, 34f, 74f, 34f, 6f, Orange)
            circle(26f, 78f, 5.5f, Cream)
            shape(Gold, 70f, 23f, 86f, 34f, 70f, 45f)
        }
        // A street sign.
        TrophyKind.STREETS_50 -> BadgeArt(BadgeShape.FIVE, Leaf, BadgeMark("50", 43f, 25f, Cream)) {
            line(50f, 60f, 50f, 100f, 6f, Brown)
            box(17f, 26f, 66f, 34f, Cream, 6f)
            box(20.5f, 29.5f, 59f, 27f, Blue, 4f)
        }
        TrophyKind.TOWN_10 -> BadgeArt(BadgeShape.SIX, Color(0xFFFFB57A)) {
            house(50f, 82f, 1.5f, Cream, Red)
        }
        TrophyKind.TOWN_50 -> BadgeArt(BadgeShape.SIX, Teal) {
            circle(72f, 27f, 9f, Gold)
            house(30f, 82f, 1f, Cream, Orange)
            house(68f, 82f, 1.15f, Color(0xFFFFD9A8), Red)
            box(0f, 82f, 100f, 18f, DeepTeal, 0f)
        }
        // The town at night, every window lit.
        TrophyKind.TOWN_95 -> BadgeArt(BadgeShape.SIX, Plum) {
            star(26f, 27f, 8f, Gold)
            circle(74f, 24f, 2f, Cream)
            box(16f, 50f, 20f, 40f, Blue, 2f)
            box(39f, 32f, 22f, 58f, Berry, 2f)
            box(64f, 44f, 20f, 46f, Teal, 2f)
            for (y in 0..2) listOf(20f, 28f).forEach { box(it, 56f + y * 9f, 4.5f, 5f, Gold, 0.5f) }
            for (y in 0..4) listOf(43.5f, 52f).forEach { box(it, 38f + y * 9f, 4.5f, 5f, Gold, 0.5f) }
            for (y in 0..3) listOf(68f, 76f).forEach { box(it, 50f + y * 9f, 4.5f, 5f, Gold, 0.5f) }
            box(0f, 84f, 100f, 16f, Ink, 0f)
        }
    }

    private fun Brush100.grid(color: Color) = listOf(26f, 50f, 74f).forEach {
        line(it, 0f, it, 100f, 2.6f, color)
        line(0f, it + 8f, 100f, it + 8f, 2.6f, color)
    }

    /** Standing on [y], [s] times as large as a small one. */
    private fun Brush100.house(x: Float, y: Float, s: Float, wall: Color, roof: Color) {
        box(x - 14f * s, y - 20f * s, 28f * s, 20f * s, wall, 1f)
        shape(roof, x - 19f * s, y - 19f * s, x, y - 37f * s, x + 19f * s, y - 19f * s)
        box(x - 4f * s, y - 12f * s, 8f * s, 12f * s, Brown, 1f)
    }

    private fun Brush100.bars(color: Color, last: Color) = listOf(9f, 13f, 11f, 18f, 26f).forEachIndexed { i, h ->
        box(24f + i * 11f, 84f - h, 8f, h, if (i == 4) last else color, 2.5f)
    }

    /** January to December: from snow over leaves and sun to frost. */
    private val MONTHS = listOf(
        Sky, Color(0xFF7FB8D8), Color(0xFF8FCB9B), Leaf, Color(0xFFA9CC55), Gold, Color(0xFFFFB03A), Orange, Color(0xFFE8703A), Red, Brown, Blue,
    )

    /** The left half of a wreath. */
    private val LAUREL = (0..6).map { i ->
        val a = (100f + i * 24f) * PI.toFloat() / 180
        50f + cos(a) * 35f to 50f + sin(a) * 35f
    }
}

/** How far the edge of a [shape] is from its middle at [angle], of the farthest it gets. */
private fun edge(shape: BadgeShape, angle: Float): Float {
    // A polygon with a corner at the top, its sides a little full, and its corners rounded off to where they meet smoothly.
    fun sides(n: Int, full: Float): Float {
        val half = PI.toFloat() / n
        val a = (((angle + PI.toFloat() / 2) % (2 * half)) + 2 * half) % (2 * half)
        val flat = cos(half) / cos(a - half)
        val cut = tan(half) * (1 - full) * half / 4
        val near = abs(a / half - 1)
        return (flat + (1 - flat) * full - cut * near * near * near * near) / (1 - cut)
    }
    return when (shape) {
        BadgeShape.ROUND -> 1f
        BadgeShape.WAVY -> 0.965f + 0.035f * cos(angle * 14)
        BadgeShape.SIX -> sides(6, 0.15f)
        BadgeShape.FIVE -> sides(5, 0.3f)
    }
}

/** The outline of a badge [r] in radius around [center], from the top round to [share] of the way. */
internal fun badgeOutline(shape: BadgeShape, center: Offset, r: Float, share: Float = 1f): Path = Path().apply {
    val steps = (STEPS * share).toInt().coerceAtLeast(1)
    for (i in 0..steps) {
        val a = 2 * PI.toFloat() * share * i / steps - PI.toFloat() / 2
        val d = r * edge(shape, a)
        val x = center.x + cos(a) * d
        val y = center.y + sin(a) * d
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    if (share >= 1f) close()
}

private const val STEPS = 120

/** The badge without its characters, filling what it is drawn on; grey while not [earned]. */
internal fun DrawScope.badge(art: BadgeArt, earned: Boolean, outline: Path, inside: Path) {
    val tint: (Color) -> Color = if (earned) { c -> c } else ::unearned
    drawPath(outline, tint(lerp(art.ground, Color.White, 0.42f)))
    drawPath(inside, tint(art.ground))
    clipPath(inside) { art.picture(Brush100(this, tint)) }
}

/** How light a colour is, as a grey that lies back on the page. */
internal fun unearned(c: Color): Color {
    val light = c.red * 0.3f + c.green * 0.59f + c.blue * 0.11f
    return lerp(FitColors.Top, FitColors.Muted, 0.08f + 0.5f * light)
}
