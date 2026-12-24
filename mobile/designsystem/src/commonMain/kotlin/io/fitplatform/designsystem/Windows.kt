package io.fitplatform.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A distance as windows: [lit] of [count], [columns] in a row. */
class Windows(val count: Int, val lit: Int, val columns: Int)

private const val KM = 1_000.0
private const val MILE = 1_609.344

/** A window for each kilometre, or mile with [miles]. Longer than planned lights more; without a plan it is what was run. */
fun windows(plannedM: Double?, ranM: Double, miles: Boolean): Windows {
    val unit = if (miles) MILE else KM
    // A watch that says 4.98 has run the 5.
    val lit = (ranM / unit + 0.05).toInt().coerceAtLeast(if (plannedM == null) 1 else 0)
    val count = maxOf(1, lit, plannedM?.let { (it / unit).roundToInt() } ?: 0)
    return Windows(count, lit, if (count > 20) 3 else 2)
}

/** Which day of the week a house is, seen from today. */
enum class HouseTime { PAST, TODAY, COMING }

private fun wall(time: HouseTime) = if (time == HouseTime.TODAY) TownColors.Yours else TownColors.Wall

private val PANE = 9.dp
private val PANE_TALL = 10.dp
private val GAP = 4.dp
private val EDGE = 5.dp
private val ROOF = 8.dp

/** How high a house with these windows stands. */
val Windows.high: Dp get() = ROOF + (PANE_TALL + GAP) * ((count + columns - 1) / columns) + EDGE * 2

/** Walls and a roof, as wide and high as they are asked to be. */
private fun DrawScope.house(color: Color) {
    val roof = ROOF.toPx()
    drawPath(Path().apply { moveTo(0f, roof); lineTo(size.width / 2, 0f); lineTo(size.width, roof); close() }, color)
    drawRect(color, Offset(0f, roof - 0.5f), Size(size.width, size.height - roof + 0.5f))
}

/** A run as a house: its windows go on one after another, from the ground up, as its page comes up. */
@Composable
fun House(windows: Windows, time: HouseTime, description: String, modifier: Modifier = Modifier) {
    val delay = LocalAppearDelay.current
    val on = remember { Animatable(if (delay == null) 1f else 0f) }
    LaunchedEffect(Unit) { if (delay != null) on.animateTo(1f, tween(FitMotion.DRAW_MS, delay + FitMotion.INSIDE_MS)) }
    val lit = if (time == HouseTime.COMING) 0 else windows.lit
    Spacer(
        modifier.size(EDGE * 2 + PANE * windows.columns + GAP * (windows.columns - 1), windows.high)
            .clearAndSetSemantics { contentDescription = description }
            .drawBehind {
                house(wall(time))
                val pane = Size(PANE.toPx(), PANE_TALL.toPx())
                for (i in 0 until windows.count) {
                    val at = Offset(
                        EDGE.toPx() + (pane.width + GAP.toPx()) * (i % windows.columns),
                        size.height - EDGE.toPx() * 2 - pane.height - (pane.height + GAP.toPx()) * (i / windows.columns),
                    )
                    drawRoundRect(TownColors.Glass, at, pane, CornerRadius(1.5.dp.toPx()))
                    val much = (on.value * lit - i).coerceIn(0f, 1f)
                    if (much > 0f) drawRoundRect(TownColors.Lamp, at, pane, CornerRadius(1.5.dp.toPx()), alpha = much)
                }
            },
    )
}

@Composable
private fun PlainHouse(time: HouseTime, description: String, modifier: Modifier, content: @Composable BoxScope.() -> Unit) = Box(
    modifier.clearAndSetSemantics { contentDescription = description }.drawBehind { house(wall(time)) }.defaultMinSize(minWidth = 32.dp)
        .padding(start = 4.dp, end = 4.dp, top = ROOF + 4.dp, bottom = 6.dp),
    contentAlignment = Alignment.Center, content = content,
)

/** A workout without a distance: a clock, lit once it is [done], and its [minutes]. */
@Composable
fun ClockHouse(minutes: String, done: Boolean, time: HouseTime, description: String, modifier: Modifier = Modifier) = PlainHouse(time, description, modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(
            Modifier.size(20.dp).drawBehind {
                val hands = if (done) TownColors.Ink else TownColors.Lamp
                drawCircle(if (done) TownColors.Lamp else TownColors.Glass)
                drawLine(hands, center, center - Offset(0f, size.height * 0.3f), 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(hands, center, center + Offset(size.width * 0.22f, 0f), 1.5.dp.toPx(), StrokeCap.Round)
            },
        )
        Text(minutes, Modifier.padding(top = 3.dp), style = signType().why, color = TownColors.textOn(wall(time)), maxLines = 1)
    }
}

/** Gym and other sports: a low house with its [icon], lit once it is [done]. */
@Composable
fun LowHouse(icon: ImageVector, done: Boolean, time: HouseTime, description: String, modifier: Modifier = Modifier) = PlainHouse(time, description, modifier) {
    Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = if (done && time != HouseTime.TODAY) TownColors.Lamp else TownColors.textOn(wall(time)))
}

/** A day of rest. */
@Composable
fun RestTree(description: String, modifier: Modifier = Modifier) = Spacer(
    modifier.size(26.dp, 40.dp).clearAndSetSemantics { contentDescription = description }.drawBehind {
        drawLine(TownColors.Nobody, Offset(size.width / 2, size.height), Offset(size.width / 2, size.height * 0.4f), 3.dp.toPx())
        drawOval(TownColors.Tree, size = Size(size.width, size.height * 0.72f))
    },
)

/**
 * A week as a floor's seven windows, [cell] wide each: those of [days], 1 for Monday, are lit in [color]. Without days
 * the curtains are drawn.
 */
@Composable
fun WeekWindows(days: Set<Int>?, color: Color, cell: Dp, modifier: Modifier = Modifier) {
    val on = rememberAppearing()
    Spacer(
        modifier.size(cell * 7, cell * 1.05f).drawBehind {
            val step = size.width / 7
            val pane = Size(step * 0.66f, size.height)
            val corner = CornerRadius(1.5.dp.toPx())
            for (i in 0 until 7) {
                val at = Offset(step * i + (step - pane.width) / 2, 0f)
                drawRoundRect(TownColors.Glass, at, pane, corner)
                if (days == null) {
                    val curtain = Size(pane.width * 0.42f, pane.height)
                    drawRoundRect(TownColors.Nobody, at, curtain, corner)
                    drawRoundRect(TownColors.Nobody, at + Offset(pane.width - curtain.width, 0f), curtain, corner)
                } else if (i + 1 in days) {
                    val much = (on() * 7 - i).coerceIn(0f, 1f)
                    if (much > 0f) drawRoundRect(color, at, pane, corner, alpha = much)
                }
            }
        },
    )
}
