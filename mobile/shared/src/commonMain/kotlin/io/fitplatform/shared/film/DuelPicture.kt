package io.fitplatform.shared.film

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.MapColors
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.MapFrame
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.activities.RaceWords
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.duel_ahead
import io.fitplatform.shared.resources.duel_behind
import io.fitplatform.shared.resources.duel_faster
import io.fitplatform.shared.resources.duel_level
import io.fitplatform.shared.resources.duel_lost
import io.fitplatform.shared.resources.duel_slower
import io.fitplatform.shared.resources.duel_split_km
import io.fitplatform.shared.resources.duel_split_mile
import io.fitplatform.shared.resources.duel_won
import io.fitplatform.shared.resources.route_seconds
import kotlin.math.abs
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private const val RACE_FROM = 1.2f
private const val RACE_TO = 12f
private const val STEPS = 120
private const val MIDDLE = 526f
private const val HALF = 30f

/** Two runs of one route as two dots on its map, the gap between them, and where it was won and lost. */
class DuelScene internal constructor(
    private val duel: Duel,
    mapFrame: MapFrame,
    measurer: TextMeasurer,
    private val words: Words,
    private val styles: Styles,
) : FilmBoard(mapFrame, measurer) {
    /** [seconds] has a # where the number goes; [facts] are what the end tells, label and value. */
    internal class Words(
        val mine: String, val other: String, val seconds: String, val ahead: String, val behind: String, val level: String, val faster: String, val slower: String,
        val facts: List<Pair<String, String>>,
    )
    internal class Styles(val name: TextStyle, val small: TextStyle, val credit: TextStyle, val size: TextStyle)

    private val places = duel.mine.points.map { mapFrame.at(it, Density(1f)) }
    private val whole = path(places.size - 1)
    private val gaps = List(STEPS + 1) { duel.gapAt(it / STEPS.toDouble()) }
    /** A few seconds are a small bend, not a leap. */
    private val most = maxOf(gaps.maxOf { abs(it) }, 10.0)

    private fun path(until: Int) = Path().apply {
        moveTo(places[0].x, places[0].y)
        for (i in 1..until) lineTo(places[i].x, places[i].y)
    }

    override fun DrawScope.draw(seconds: Float) {
        val clock = ((seconds - RACE_FROM) / (RACE_TO - RACE_FROM)).coerceIn(0f, 1f) * duel.seconds
        val done = clock >= duel.seconds
        val share = duel.behindShare(clock)
        val gap = duel.gapAt(share)
        scale(size.width / WIDE, size.height / HIGH, Offset.Zero) {
            ground()
            route(clock)
            shade(clearUntil = 340f)
            runner(words.mine, FitColors.Accent, minOf(clock, duel.mine.seconds), 24f)
            runner(words.other, FitColors.White, minOf(clock, duel.other.seconds), 50f)
            val s = abs(gap).roundToInt()
            text(if (s < 60) words.seconds.replace("#", "$s") else ActivityFormat.duration(s.toDouble())!!, styles.size, 20f, 396f)
            val word = when {
                s == 0 -> words.level
                gap < 0 -> if (done) words.faster else words.ahead
                else -> if (done) words.slower else words.behind
            }
            text(word, styles.name, 22f, 456f, if (gap < 0 && s > 0) FitColors.Accent else FitColors.White)
            course(share.toFloat())
            words.facts.forEachIndexed { i, (label, value) ->
                val shown = ((seconds - RACE_TO - 0.4f - i * 0.45f) / 0.4f).coerceIn(0f, 1f)
                if (shown <= 0f) return@forEachIndexed
                val y = 570f + 20f * i + 6f * (1f - shown)
                text(label, styles.small, 22f, y, FitColors.Muted, shown)
                text(value, styles.small, 112f, y, alpha = shown)
            }
            if (map != null) text(MapStyle.CREDIT, styles.credit, 22f, 618f, FitColors.Muted)
        }
    }

    private fun DrawScope.runner(name: String, color: Color, time: Double, y: Float) {
        drawCircle(color, 5f, Offset(27f, y + 10f))
        text(name, styles.small, 42f, y)
        text(ActivityFormat.duration(time)!!, styles.small, 292f, y)
    }

    private fun DrawScope.route(clock: Double) {
        val mine = duel.mine.at((clock / duel.mine.seconds).toFloat())
        val other = duel.other.at((clock / duel.other.seconds).toFloat())
        val (here, there) = mapFrame.at(mine.at, Density(1f)) to mapFrame.at(other.at, Density(1f))
        drawPath(whole, FitColors.White, alpha = 0.22f, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path(mine.index).apply { lineTo(here.x, here.y) }, FitColors.Accent, style = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        for ((at, color) in listOf(there to FitColors.White, here to FitColors.Accent)) {
            drawCircle(MapColors.Block, 10f, at)
            drawCircle(color, 7.5f, at)
        }
    }

    /** The gap along the way: above the line ahead, below it behind, as far as both have come. */
    private fun DrawScope.course(share: Float) {
        val wide = WIDE - 44f
        fun y(gap: Double) = MIDDLE + HALF * (gap / most).toFloat()
        drawLine(FitColors.Bar, Offset(22f, MIDDLE), Offset(22f + wide, MIDDLE), 1.5f)
        val line = Path().apply { gaps.forEachIndexed { i, g -> (22f + wide * i / STEPS).let { x -> if (i == 0) moveTo(x, y(g)) else lineTo(x, y(g)) } } }
        val area = Path().apply {
            addPath(line)
            lineTo(22f + wide, MIDDLE)
            lineTo(22f, MIDDLE)
            close()
        }
        val until = 22f + wide * share
        for ((top, color) in listOf(MIDDLE - HALF - 4f to FitColors.Accent, MIDDLE to FitColors.White)) {
            clipRect(left = 0f, top = top, right = until, bottom = top + HALF + 4f) {
                drawPath(area, color, alpha = 0.28f)
                drawPath(line, color, style = Stroke(2.5f, join = StrokeJoin.Round))
            }
        }
        val at = share * STEPS
        val i = at.toInt().coerceAtMost(STEPS - 1)
        drawCircle(FitColors.White, 4f, Offset(until, y(gaps[i] + (gaps[i + 1] - gaps[i]) * (at - i))))
    }
}

/** [mine] and [other] name the two runs. */
@Composable
internal fun rememberDuelScene(duel: Duel, mine: String, other: String, units: UnitSystem): DuelScene {
    val miles = units == UnitSystem.IMPERIAL
    val splits = remember(duel, miles) { duel.splits(if (miles) Units.METERS_PER_MILE else Units.METERS_PER_KM) }
    @Composable
    fun fact(label: String, split: DuelSplit?): Pair<String, String>? =
        split?.let { label to stringResource(if (miles) Res.string.duel_split_mile else Res.string.duel_split_km, it.number, RaceWords.gap(abs(it.seconds)).resolve()) }
    val words = DuelScene.Words(
        mine = mine, other = other,
        seconds = stringResource(Res.string.route_seconds, 7).replace("7", "#"),
        ahead = stringResource(Res.string.duel_ahead), behind = stringResource(Res.string.duel_behind), level = stringResource(Res.string.duel_level),
        faster = stringResource(Res.string.duel_faster), slower = stringResource(Res.string.duel_slower),
        facts = listOfNotNull(
            fact(stringResource(Res.string.duel_won), splits.minByOrNull { it.seconds }?.takeIf { it.seconds <= -1 }),
            fact(stringResource(Res.string.duel_lost), splits.maxByOrNull { it.seconds }?.takeIf { it.seconds >= 1 }),
        ),
    )
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer(cacheSize = 48)
    val scene = remember(duel, units, measurer) {
        val bounds = MapBounds.around(listOfNotNull(RouteGeometry.of(duel.mine.points), RouteGeometry.of(duel.other.points)))!!
        DuelScene(
            duel, MapFrame.fit(bounds, DpSize(WIDE.dp, HIGH.dp), left = 36.dp, top = 96.dp, right = 36.dp, bottom = 262.dp),
            measurer, words,
            DuelScene.Styles(name = type.titleLarge, small = type.bodyMedium, credit = type.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp), size = type.displayMedium),
        )
    }
    LoadMap(scene)
    return scene
}
