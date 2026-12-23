package io.fitplatform.shared.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitMotion
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.LocalAppearDelay
import io.fitplatform.designsystem.LocalPageEntrance
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.rememberAppearing
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.PICTURE_NOT_SHARED
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.rememberPictureSharer
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.poster_longest
import io.fitplatform.shared.resources.poster_picture
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.share_button
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.fullScreenDialog
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The shape of every run of a year in rows, oldest first: only shapes, no map, so nobody sees where they are. */
data class YearPoster(
    /** Each run's stretches, in a square from 0 to 1. */
    val shapes: List<List<List<Offset>>>,
    /** Which of [shapes] is the furthest run. */
    val longest: Int,
    val longestM: Double,
) {
    companion object {
        /** Fewer make no picture. */
        const val FEWEST = 6

        /** [runs] with their routes, newest first. Null when there are too few. */
        fun of(runs: List<Pair<ActivitySummary, RouteGeometry>>): YearPoster? {
            if (runs.size < FEWEST) return null
            val old = runs.reversed()
            val longest = old.indices.maxBy { old[it].first.distanceM ?: 0.0 }
            return YearPoster(old.map { shape(it.second) }, longest, old[longest].first.distanceM ?: 0.0)
        }

        private fun shape(r: RouteGeometry): List<List<Offset>> {
            val squeeze = cos((r.south + r.north) / 2 * PI / 180)
            val wide = (r.east - r.west) * squeeze
            val high = r.north - r.south
            val most = maxOf(wide, high, 1e-6)
            return r.segments.map { s -> s.map { (lat, lng) -> Offset((0.5 + ((lng - r.west) * squeeze - wide / 2) / most).toFloat(), (0.5 - (lat - r.south - high / 2) / most).toFloat()) } }
        }

        /** How many beside each other leave the largest squares for [n] of them. */
        fun columns(n: Int, wide: Float, high: Float): Int = (1..n).maxBy { c -> minOf(wide / c, high / ceil(n / c.toFloat())) }
    }
}

/** The poster on a sheet 400 by 600, drawn at any size, on any thread. */
internal class PosterPicture(private val poster: YearPoster, private val words: Words, private val styles: Styles, private val measurer: TextMeasurer) {
    class Words(val name: String, val distance: String, val runs: String, val time: String, val longest: String)
    class Styles(val large: TextStyle, val middle: TextStyle, val small: TextStyle)

    private val columns = YearPoster.columns(poster.shapes.size, GRID.width, GRID.height)
    private val rows = ceil(poster.shapes.size / columns.toFloat()).toInt()
    private val cell = minOf(GRID.width / columns, GRID.height / rows)
    private val paths = poster.shapes.mapIndexed { i, shape ->
        val left = (WIDE - cell * columns) / 2 + cell * (i % columns)
        val top = TOP + (GRID.height - cell * rows) / 2 + cell * (i / columns)
        fun place(o: Offset) = Offset(left + cell * (0.13f + 0.74f * o.x), top + cell * (0.13f + 0.74f * o.y))
        Path().apply { shape.forEach { s -> s.forEachIndexed { k, o -> place(o).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } } }
    }
    private val stroke = Stroke((cell * 0.045f).coerceIn(0.9f, 3.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)

    /** With the first [share] of the runs. */
    fun DrawScope.draw(share: Float = 1f) = scale(size.width / WIDE, size.height / HIGH, Offset.Zero) {
        drawRect(MapColors.Block, size = Size(WIDE, HIGH))
        text(words.name, styles.large, 24f, 22f)
        val shown = (paths.size * share).toInt()
        for (i in 0 until shown) if (i != poster.longest) drawPath(paths[i], FitColors.Accent, style = stroke)
        if (poster.longest < shown) drawPath(paths[poster.longest], FitColors.White, style = stroke)
        text(words.distance, styles.large, 24f, 488f)
        text(words.runs, styles.middle, 24f, 548f, FitColors.Muted)
        end(words.time, styles.middle, 548f, FitColors.Muted)
        end(words.longest, styles.small, 516f, FitColors.White)
    }

    private fun DrawScope.text(words: String, style: TextStyle, x: Float, y: Float, color: Color = FitColors.White) = drawText(laid(words, style), color, Offset(x, y))
    private fun DrawScope.end(words: String, style: TextStyle, y: Float, color: Color) = laid(words, style).let { drawText(it, color, Offset(WIDE - 24f - it.size.width, y)) }

    // On the sheet one dp and one sp are both 1, whatever text size the phone is set to.
    private fun laid(words: String, style: TextStyle) =
        measurer.measure(words, style, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = WIDE.toInt()), layoutDirection = LayoutDirection.Ltr, density = Density(1f))

    /** As a picture to send, 1200 by 1800. */
    fun bitmap(): ImageBitmap {
        val picture = ImageBitmap((WIDE * 3).toInt(), (HIGH * 3).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(picture.width.toFloat(), picture.height.toFloat())) { draw() }
        return picture
    }

    companion object {
        const val WIDE = 400f
        const val HIGH = 600f
        private const val TOP = 92f
        private val GRID = Size(360f, 384f)
    }
}

/** The poster as it will be sent: the runs come onto it one after another, as they did in the year. */
@Composable
internal fun PosterDialog(poster: YearPoster, r: YearRunning, units: UnitSystem, onClose: () -> Unit) {
    val measurer = rememberTextMeasurer()
    val type = MaterialTheme.typography
    val words = PosterPicture.Words(
        name = r.year?.toString() ?: listOf(r.since, r.periods.last().year).distinct().joinToString("–"),
        distance = YearFormat.distance(r.meters, units).resolve(),
        runs = pluralStringResource(Res.plurals.runs_count, r.runs, r.runs),
        time = YearFormat.hours(r.seconds).resolve(),
        longest = stringResource(Res.string.poster_longest, ActivityFormat.distanceShort(poster.longestM, units).resolve()),
    )
    val picture = remember(poster, words.distance) { PosterPicture(poster, words, PosterPicture.Styles(type.displayMedium, type.titleMedium, type.bodyMedium), measurer) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UiText?>(null) }
    val share = rememberPictureSharer { error = it }
    val description = stringResource(Res.string.poster_picture, words.name)
    Dialog(onDismissRequest = onClose, properties = fullScreenDialog()) {
        CompositionLocalProvider(LocalPageEntrance provides null, LocalAppearDelay provides 0) {
            Column(
                Modifier.fillMaxSize().background(FitColors.Ground).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth()) { RoundButton(FitIcons.Close, stringResource(Res.string.map_close), onClose) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    val width = minOf(maxWidth, maxHeight * 2 / 3, 440.dp)
                    val coming = rememberAppearing(durationMillis = 1_800, easing = FitMotion.Ease)
                    Canvas(Modifier.size(width, width * 1.5f).clip(MaterialTheme.shapes.large).testTag(TestTags.POSTER).semantics { contentDescription = description }) {
                        with(picture) { draw(coming()) }
                    }
                }
                error?.let { Text(it.resolve(), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
                FitPrimaryButton(
                    stringResource(Res.string.share_button),
                    onClick = {
                        error = null
                        busy = true
                        scope.launch {
                            val made = withContext(Dispatchers.Default) { runCatching { picture.bitmap() }.getOrNull() }
                            if (made == null) error = PICTURE_NOT_SHARED else share(made, "running-${words.name}")
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.SHARE_PICTURE),
                    loading = busy,
                )
            }
        }
    }
}
