package io.fitplatform.shared.film

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.fitplatform.contracts.api.activity.garminAttribution
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.MapColors
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.MapFrame
import io.fitplatform.shared.activities.MapPictures
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.film_play_again
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** The film is laid out on a sheet this large, whatever it is drawn on. */
internal const val WIDE = 360f
internal const val HIGH = 640f

/** Seconds: the name and the place first, then the run, then its totals stay. */
private const val RUN_FROM = 1.2f
private const val RUN_TO = 12.2f

/** A film that can be played and made into a video: any moment of it can be drawn, on any thread. */
abstract class FilmBoard internal constructor(internal val mapFrame: MapFrame, private val measurer: TextMeasurer) {
    /** Null until it has come from the network, or without a connection. */
    var map: ImageBitmap? by mutableStateOf(null)
        internal set

    /** The picture at [seconds] into the film. */
    abstract fun DrawScope.draw(seconds: Float)

    /** The map, darker at the top and the foot where the words go. */
    protected fun DrawScope.ground() {
        drawRect(MapColors.Block, size = Size(WIDE, HIGH))
        map?.let { drawImage(it, dstSize = IntSize(WIDE.toInt(), HIGH.toInt())) }
    }

    protected fun DrawScope.shade(clearUntil: Float = 372f) {
        drawRect(Brush.verticalGradient(listOf(MapColors.Block, Color.Transparent), 0f, 110f), size = Size(WIDE, 110f))
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.32f to MapColors.Block, startY = clearUntil, endY = HIGH), Offset(0f, clearUntil), Size(WIDE, HIGH - clearUntil))
    }

    protected fun DrawScope.text(words: String, style: TextStyle, x: Float, y: Float, color: Color = FitColors.White, alpha: Float = 1f) {
        // On the sheet one dp and one sp are both 1, whatever text size the phone is set to.
        val laid = measurer.measure(words, style, overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = (WIDE - x - 12f).toInt()), layoutDirection = LayoutDirection.Ltr, density = Density(1f))
        drawText(laid, color, Offset(x, y), alpha)
    }
}

/** All that is drawn in a film but the time: worked out once, then any moment of it can be drawn on any thread. */
class FilmScene internal constructor(
    val film: Film,
    mapFrame: MapFrame,
    measurer: TextMeasurer,
    private val run: ActivitySummary,
    private val units: UnitSystem,
    private val words: Words,
    private val styles: Styles,
) : FilmBoard(mapFrame, measurer) {
    internal class Words(val name: String, val day: String, val distance: String, val time: String, val pace: String, val bpm: String, val from: String?)
    internal class Styles(val name: TextStyle, val small: TextStyle, val credit: TextStyle, val size: TextStyle, val number: TextStyle)

    private val places = film.points.map { mapFrame.at(it, Density(1f)) }

    override fun DrawScope.draw(seconds: Float) {
        val u = ((seconds - RUN_FROM) / (RUN_TO - RUN_FROM)).coerceIn(0f, 1f)
        val now = film.at(u)
        scale(size.width / WIDE, size.height / HIGH, Offset.Zero) {
            ground()
            route(now, seconds)
            shade()
            hills(u)
            text(words.name, styles.name, 22f, 26f)
            text(words.day, styles.small, 22f, 54f, FitColors.Muted)
            numbers(now, seconds, u)
            if (map != null) text(MapStyle.CREDIT, styles.credit, 22f, 606f, FitColors.Muted)
            words.from?.let { text(it, styles.credit, 22f, 620f, FitColors.Muted) }
        }
    }

    private fun DrawScope.route(now: FilmMoment, seconds: Float) {
        val path = Path().apply {
            moveTo(places[0].x, places[0].y)
            for (i in 1..now.index) lineTo(places[i].x, places[i].y)
        }
        val here = mapFrame.at(now.at, Density(1f))
        path.lineTo(here.x, here.y)
        drawPath(path, MapColors.Block, style = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, FitColors.Accent, style = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(FitColors.White, 4.5f, places[0])
        // A ring opens where the run ended.
        val after = (seconds - RUN_TO) / 0.8f
        if (after in 0f..1f) drawCircle(FitColors.Accent, 9f + 26f * after, here, alpha = 1f - after, style = Stroke(3f))
        drawCircle(FitColors.Accent, 9f, here)
        drawCircle(FitColors.White, 5f, here)
    }

    /** The run's own hills along the foot, orange as far as it has come. */
    private fun DrawScope.hills(u: Float) {
        val heights = film.hills ?: return
        val path = Path().apply {
            moveTo(0f, 602f)
            heights.forEachIndexed { i, h -> lineTo(WIDE * i / heights.lastIndex, 590f - 38f * h) }
            lineTo(WIDE, 602f)
            close()
        }
        // They fade out above the credits, which stay readable.
        fun fading(color: Color) = Brush.verticalGradient(listOf(color, Color.Transparent), 560f, 602f)
        drawPath(path, fading(FitColors.Bar), alpha = 0.45f)
        clipRect(right = WIDE * u, bottom = HIGH) { drawPath(path, fading(FitColors.Accent), alpha = 0.7f) }
    }

    private fun DrawScope.numbers(now: FilmMoment, seconds: Float, u: Float) {
        // Four times a second is as fast as a changing pace can be read.
        val calm = film.at((((seconds * 4).toInt() / 4f - RUN_FROM) / (RUN_TO - RUN_FROM)).coerceIn(0f, 1f))
        val done = u >= 1f
        val per = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
        now.meters?.let { text(words.distance.replace("#", ActivityFormat.fixed(it / per, 2)), styles.size, 20f, 436f) }
        val columns = listOfNotNull(
            ActivityFormat.duration(now.seconds)?.let { it to words.time },
            ActivityFormat.paceOrSpeedNumber(run.sport, if (done) run.avgSpeedMps else calm.speedMps, units)?.let { when (it) { is UiText.Plain -> it.text; is UiText.Number -> it.text; else -> null } }?.let { it to words.pace },
            (if (done) run.avgHr else calm.heart)?.takeIf { film.hasHeart }?.let { "$it" to words.bpm },
        )
        columns.forEachIndexed { i, (number, label) ->
            text(number, styles.number, 22f + 112f * i, 500f)
            text(label, styles.small, 22f + 112f * i, 527f, FitColors.Muted)
        }
    }
}

/** The scene of [film], with its map once that is here. */
@Composable
internal fun rememberFilmScene(film: Film, run: ActivitySummary, units: UnitSystem, zone: TimeZone): FilmScene? {
    val start = ActivityFormat.localStart(run.startAt, run.utcOffsetS, zone)
    val words = FilmScene.Words(
        name = run.name.ifBlank { null } ?: ActivityFormat.sportLabel(run.sport).resolve(),
        day = Dates.fullDate(start.date, ServerClock.now().toLocalDateTime(zone).year).resolve(),
        distance = ActivityFormat.distanceUnit("#", units).resolve(),
        time = stringResource(Res.string.detail_time),
        pace = ActivityFormat.paceOrSpeedUnit(run.sport, units).resolve(),
        bpm = ActivityFormat.bpm(0).resolve().removePrefix("0").trim(),
        // Garmin asks that what shows its data name the device.
        from = garminAttribution(run.source, run.device),
    )
    val type = MaterialTheme.typography
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val scene = remember(film, run, units, zone, measurer) {
        val bounds = RouteGeometry.of(film.points)?.let { MapBounds.around(listOf(it)) } ?: return@remember null
        FilmScene(
            film, MapFrame.fit(bounds, DpSize(WIDE.dp, HIGH.dp), left = 40.dp, top = 104.dp, right = 40.dp, bottom = 236.dp),
            measurer, run, units, words,
            FilmScene.Styles(name = type.titleLarge, small = type.bodyMedium, credit = type.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp), size = type.displayMedium, number = type.titleLarge),
        )
    }
    if (scene != null) LoadMap(scene)
    return scene
}

/** Fetches the film's map, again and again until it is here. */
@Composable
internal fun LoadMap(board: FilmBoard) = LaunchedEffect(board) {
    var wait = 4L
    while (board.map == null) {
        board.map = MapPictures.load(board.mapFrame, Density(2f), rest = {})
        if (board.map == null) delay(wait * 1000)
        wait = minOf(wait * 2, 60)
    }
}

/** Plays the film once and stays on its last picture; a tap plays it again. Not while [still]: the phone is busy then. */
@Composable
internal fun FilmPlayer(scene: FilmBoard, still: Boolean, modifier: Modifier = Modifier) {
    var plays by remember { mutableIntStateOf(0) }
    var played by remember { mutableIntStateOf(0) }
    val clock = remember { Animatable(0f) }
    LaunchedEffect(plays, still) {
        if (still) return@LaunchedEffect
        if (played != plays) {
            clock.snapTo(0f)
            played = plays
        }
        clock.animateTo(Film.SECONDS.toFloat(), tween(((Film.SECONDS - clock.value) * 1000).roundToInt(), easing = LinearEasing))
    }
    val words = stringResource(Res.string.film_play_again)
    Canvas(modifier.clickable(interactionSource = null, indication = null, enabled = !still, role = Role.Button) { plays++ }.semantics { contentDescription = words }) {
        with(scene) { draw(clock.value) }
    }
}
