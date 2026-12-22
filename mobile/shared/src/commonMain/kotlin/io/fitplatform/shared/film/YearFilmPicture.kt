package io.fitplatform.shared.film

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.MapFrame
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.progress.YearFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.year_best_month
import io.fitplatform.shared.resources.year_days
import io.fitplatform.shared.resources.year_longest
import io.fitplatform.shared.resources.year_time
import io.fitplatform.shared.resources.year_trophies
import kotlin.math.roundToInt
import kotlinx.datetime.Month
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Seconds: the year's name first, then its days, then what it came to. */
private const val DAYS_FROM = 0.8f
private const val DAYS_TO = 10.8f

/** One thing after the other at the end. */
private const val FACT_EVERY = 0.45f

/** The film of a year: every run drawn on one map as its day comes, months growing at the foot, and what it came to. */
class YearScene internal constructor(
    private val film: YearFilm,
    mapFrame: MapFrame,
    measurer: TextMeasurer,
    private val units: UnitSystem,
    private val words: Words,
    private val styles: Styles,
) : FilmBoard(mapFrame, measurer) {
    /** [distance], [oneRun] and [runs] have a # where their number goes; [facts] are what the end tells, label and value. */
    internal class Words(val months: List<String>, val initials: List<String>, val distance: String, val total: String, val oneRun: String, val runs: String, val facts: List<Pair<String, String>>)
    internal class Styles(val name: TextStyle, val small: TextStyle, val credit: TextStyle, val size: TextStyle)

    private val lines = film.runs.map { run -> run.route?.segments?.map { s -> s.map { mapFrame.at(it, Density(1f)) } } }
    private val whole = lines.map { it?.let { all -> Path().apply { all.forEach { line(it, it.size) } } } }
    private val months = film.running.periods.filter { it.month!! >= film.first.month }

    private fun Path.line(points: List<Offset>, count: Int) {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until count) lineTo(points[i].x, points[i].y)
    }

    override fun DrawScope.draw(seconds: Float) {
        val u = ((seconds - DAYS_FROM) / (DAYS_TO - DAYS_FROM)).coerceIn(0f, 1f)
        val now = film.at(u)
        val end = ((seconds - DAYS_TO) / 0.5f).coerceIn(0f, 1f)
        scale(size.width / WIDE, size.height / HIGH, Offset.Zero) {
            ground()
            routes(u)
            shade(clearUntil = 340f)
            text("${film.year}", styles.size, 20f, 20f)
            if (end < 1f) text(words.months[now.date.month.ordinal], styles.name, 22f, 80f, FitColors.Accent, 1f - end)
            val per = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
            text(if (u >= 1f) words.total else words.distance.replace("#", RecoveryFormat.grouped((now.meters / per).roundToInt())), styles.size, 20f, 402f)
            text((if (now.runs == 1) words.oneRun else words.runs).replace("#", "${now.runs}"), styles.name, 22f, 462f)
            if (end < 1f) months(u, 1f - end)
            words.facts.forEachIndexed { i, (label, value) ->
                val shown = ((seconds - DAYS_TO - 0.4f - i * FACT_EVERY) / 0.4f).coerceIn(0f, 1f)
                if (shown <= 0f) return@forEachIndexed
                val y = 498f + 21f * i + 6f * (1f - shown)
                text(label, styles.small, 22f, y, FitColors.Muted, shown)
                text(value, styles.small, 140f, y, alpha = shown)
            }
            if (map != null) text(MapStyle.CREDIT, styles.credit, 22f, 616f, FitColors.Muted)
        }
    }

    /** Runs that are done stay, thin and dim, so that roads run often glow; the one being run is bright. */
    private fun DrawScope.routes(u: Float) {
        film.runs.forEachIndexed { i, run ->
            if (film.drawn(run, u) >= 1f) whole[i]?.let { drawPath(it, FitColors.Accent, alpha = 0.42f, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
        film.runs.forEachIndexed { i, run ->
            val part = film.drawn(run, u)
            val all = lines[i]
            if (all == null || part <= 0f || part >= 1f) return@forEachIndexed
            var left = (all.sumOf { it.size } * part).toInt().coerceAtLeast(2)
            var head = all[0][0]
            val path = Path().apply {
                for (segment in all) {
                    val count = minOf(left, segment.size)
                    if (count < 1) break
                    line(segment, count)
                    head = segment[count - 1]
                    left -= count
                }
            }
            drawPath(path, MapColors.Block, style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, FitColors.Accent, style = Stroke(3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(FitColors.White, 4f, head)
        }
    }

    /** The distance of each month, as far as the film has come. */
    private fun DrawScope.months(u: Float, alpha: Float) {
        val most = months.maxOf { it.meters }.takeIf { it > 0 } ?: return
        val step = (WIDE - 44f) / months.size
        val wide = minOf(step * 0.62f, 22f)
        val now = film.at(u).date
        months.forEachIndexed { i, m ->
            val month = m.month!!
            // A month grows over its own days.
            val part = when {
                month < now.month -> 1f
                month > now.month -> 0f
                else -> if (u >= 1f) 1f else now.day / 31f
            }
            val x = 22f + step * i + (step - wide) / 2
            val high = (62f * (m.meters / most).toFloat() * part).coerceAtLeast(3f)
            drawRoundRect(if (month == now.month) FitColors.Accent else FitColors.White, Offset(x, 584f - high), Size(wide, high), CornerRadius(4f), alpha = alpha * if (part == 0f) 0.2f else 1f)
            text(words.initials[month.ordinal], styles.credit, x + wide / 2 - 3f, 590f, FitColors.Muted, alpha)
        }
    }
}

@Composable
internal fun rememberYearScene(film: YearFilm, units: UnitSystem): YearScene {
    val r = film.running
    val best = r.periods.maxBy { it.meters }
    val runs = pluralStringResource(Res.plurals.runs_count, 2, 2).replace("2", "#")
    val words = YearScene.Words(
        months = Month.entries.map { Dates.month(it).resolve() },
        initials = Month.entries.map { Dates.shortMonth(it).resolve().take(1) },
        distance = ActivityFormat.distanceUnit("#", units).resolve(),
        total = YearFormat.distance(r.meters, units).resolve(),
        oneRun = pluralStringResource(Res.plurals.runs_count, 1, 1).replace("1", "#"),
        runs = runs,
        facts = listOfNotNull(
            stringResource(Res.string.year_time).replaceFirstChar { it.uppercase() } to YearFormat.hours(r.seconds).resolve(),
            stringResource(Res.string.year_days).replaceFirstChar { it.uppercase() } to "${r.days}",
            r.longest?.let { stringResource(Res.string.year_longest) to (ActivityFormat.distance(it.distanceM, units)?.resolve() ?: "") },
            best.month?.let { stringResource(Res.string.year_best_month) to "${Dates.month(it).resolve()}, ${YearFormat.distance(best.meters, units).resolve()}" },
            film.trophies.takeIf { it > 0 }?.let { stringResource(Res.string.year_trophies) to "$it" },
        ),
    )
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer(cacheSize = 48)
    val scene = remember(film, units, measurer) {
        YearScene(
            film, MapFrame.fit(MapBounds.around(film.runs.mapNotNull { it.route })!!, DpSize(WIDE.dp, HIGH.dp), left = 24.dp, top = 104.dp, right = 24.dp, bottom = 256.dp),
            measurer, units, words,
            YearScene.Styles(name = type.titleLarge, small = type.bodyMedium, credit = type.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp), size = type.displayMedium),
        )
    }
    LoadMap(scene)
    return scene
}
