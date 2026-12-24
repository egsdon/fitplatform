package io.fitplatform.shared.eyes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import io.fitplatform.designsystem.TownColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Metres: [f] forward, [r] to the right, [z] up. */
private class P(val f: Double, val r: Double, val z: Double) {
    fun reach(angle: Double, length: Double) = P(f + sin(turn(angle)) * length, r, z - cos(turn(angle)) * length)
}

/** [worn] on the head, so drawn after it. */
private class Limb(val a: P, val b: P, val width: Double, val color: Color, val worn: Boolean = false)

private fun turn(degrees: Double) = degrees * PI / 180

private val Skin = Color(0xFFFFE9CF)
private val Shorts = Color(0xFF3A2E63)

/** The far side of a body at dusk: not black. */
private val Shade = Color(0xFF5B3357)

/** A runner's body at [phase] of a stride (0 to 1), as limbs in space: no model, no pictures. */
private fun pose(phase: Double, kit: Color): List<Limb> = buildList {
    val t = 2 * PI * phase
    val hip = 0.80 + 0.04 * cos(2 * t)
    val lean = turn(11.0)
    val chest = P(sin(lean) * 0.46, 0.0, hip + cos(lean) * 0.46)
    for (side in listOf(1.0, -1.0)) {
        val s = if (side > 0) t else t + PI
        val thigh = 12 + 40 * sin(s)
        val bend = 18 + 88 * cos(s).coerceAtLeast(0.0).pow(1.2)
        val top = P(0.0, 0.10 * side, hip)
        val knee = top.reach(thigh, 0.39)
        val ankle = knee.reach(thigh - bend, 0.37)
        add(Limb(top.reach(thigh, 0.2), knee, 0.175, Skin))
        add(Limb(top, top.reach(thigh, 0.24), 0.25, Shorts))
        add(Limb(knee, ankle, 0.145, Skin))
        add(Limb(ankle, ankle.reach(thigh - bend + 95, 0.17), 0.155, kit))
        val shoulder = P(chest.f, 0.21 * side, chest.z - 0.03)
        val upper = -8 - 42 * sin(s)
        val elbow = shoulder.reach(upper, 0.28)
        add(Limb(shoulder, elbow, 0.14, kit))
        add(Limb(elbow, elbow.reach(upper + 98, 0.23), 0.115, Skin))
        add(Limb(P(0.0, 0.07 * side, hip + 0.06), P(chest.f, 0.11 * side, chest.z - 0.04), 0.24, kit))
    }
    val neck = P(chest.f + 0.03, 0.0, chest.z + 0.06)
    add(Limb(neck, P(neck.f + 0.03, 0.0, neck.z + 0.06), 0.12, Skin))
    val head = P(neck.f + 0.06, 0.0, neck.z + 0.19)
    add(Limb(head, P(head.f + 0.01, 0.0, head.z + 0.04), 0.29, Skin))
    // A cap: its peak shows where they look.
    add(Limb(P(head.f - 0.03, 0.0, head.z + 0.11), P(head.f + 0.02, 0.0, head.z + 0.115), 0.27, kit, worn = true))
    for (side in listOf(1.0, -1.0)) add(Limb(P(head.f + 0.10, 0.05 * side, head.z + 0.085), P(head.f + 0.21, 0.03 * side, head.z + 0.065), 0.06, kit, worn = true))
}

/** A runner in [kit], as someone behind them sees them: [heading] is where they run to, in degrees from straight ahead. */
internal fun DrawScope.runner(phase: Double, kit: Color, heading: Double, spot: Spot) {
    val unit = spot.metre
    val feet = spot.feet
    val c = cos(turn(heading))
    val s = sin(turn(heading))
    val up = cos(turn(OVER))
    val flat = sin(turn(OVER))
    fun away(p: P) = p.f * c - p.r * s
    fun on(p: P) = Offset(feet.x + ((p.f * s + p.r * c) * unit).toFloat(), feet.y - ((p.z * up + away(p) * flat) * unit).toFloat())
    fun far(l: Limb) = (away(l.a) + away(l.b)) * up - (l.a.z + l.b.z) * flat

    val shadow = Size(0.52f * unit, 0.52f * flat.toFloat() * unit)
    drawOval(TownColors.Ink.copy(alpha = 0.45f), Offset(feet.x - shadow.width / 2, feet.y - shadow.height / 2), shadow)
    val limbs = pose(phase, kit).sortedWith(compareBy({ it.worn }, { -far(it) }))
    // A dark edge around the whole figure first, so that it reads on any street.
    for (l in limbs) drawLine(TownColors.Ink, on(l.a), on(l.b), (l.width * unit).toFloat() + 0.09f * unit, StrokeCap.Round)
    val near = limbs.minOf(::far)
    val deep = (limbs.maxOf(::far) - near).coerceAtLeast(0.01)
    for (l in limbs) {
        val w = (l.width * unit).toFloat()
        val base = lerp(l.color, Shade, (0.06 + 0.34 * (far(l) - near) / deep).toFloat())
        drawLine(base, on(l.a), on(l.b), w, StrokeCap.Round)
        // The low sun, from the right: each limb is round.
        val glint = Offset(w * 0.16f, -w * 0.12f)
        drawLine(lerp(base, Color.White, 0.30f), on(l.a) + glint, on(l.b) + glint, w * 0.42f, StrokeCap.Round)
    }
}

/** Seen from this many degrees over them: a little, so that the feet stand on the ground. */
private const val OVER = 8.0
