package io.fitplatform.shared.activities

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.LocalPageMoving
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.rememberAppearing
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.licence_streets_text
import io.fitplatform.shared.resources.map_of_route
import io.fitplatform.shared.resources.route_shape
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** A numbered place on the route: after 1 km, 2 km, … */
data class RouteMark(val label: String, val at: Pair<Double, Double>)

/** Shows a run where it was: [route] in orange over a still picture of the map, or on plain ground while there is none. */
@Composable
fun RoutePicture(
    route: RouteGeometry?,
    modifier: Modifier = Modifier,
    /** Other runs, fainter, under it. */
    others: List<RouteGeometry> = emptyList(),
    /** What other people have, in white. */
    rivals: RouteGeometry? = null,
    /** What the picture shows all of; the routes unless given. */
    bounds: MapBounds? = null,
    /** Kept clear of the route: what lies over the picture's edges. */
    padding: PaddingValues = PaddingValues(24.dp),
    lineWidth: Dp = 5.dp,
    marks: List<RouteMark> = emptyList(),
    /** The moment picked on a chart; asked for only as it is drawn, so moving it redraws nothing else. */
    cursor: (() -> Pair<Double, Double>?)? = null,
    /** Without the map, for pictures too small to read one. */
    streets: Boolean = true,
    /** Where the credit of the map's makers goes, from the bottom; null where the page shows it elsewhere. */
    creditBottom: Dp? = null,
    onTap: (() -> Unit)? = null,
    description: String? = null,
    /** For the small ones in a list, how large they are: finding out first would cost each more than drawing it. */
    size: DpSize? = null,
    /** Whether [route] is a run, which starts somewhere; not for a set of streets. */
    startDot: Boolean = true,
) {
    val shown = bounds ?: remember(route, others) { MapBounds.around(listOfNotNull(route) + others) } ?: return
    val picture: @Composable BoxScope.(DpSize) -> Unit = { of ->
        Picture(of, shown, route, others, rivals, padding, lineWidth, marks, cursor, streets, creditBottom, onTap, description, small = size != null, startDot = startDot)
    }
    val ground = modifier.clipToBounds().background(MapColors.Block)
    if (size != null) Box(ground.size(size)) { picture(size) } else BoxWithConstraints(ground) { picture(DpSize(maxWidth, maxHeight)) }
}

@Composable
private fun BoxScope.Picture(
    size: DpSize,
    shown: MapBounds,
    route: RouteGeometry?,
    others: List<RouteGeometry>,
    rivals: RouteGeometry?,
    padding: PaddingValues,
    lineWidth: Dp,
    marks: List<RouteMark>,
    cursor: (() -> Pair<Double, Double>?)?,
    streets: Boolean,
    creditBottom: Dp?,
    onTap: (() -> Unit)?,
    description: String?,
    small: Boolean,
    startDot: Boolean,
) {
    val ltr = LocalLayoutDirection.current
    val frame = remember(shown, size, padding, ltr) {
        MapFrame.fit(
            shown, size,
            left = padding.calculateStartPadding(ltr), top = padding.calculateTopPadding(),
            right = padding.calculateEndPadding(ltr), bottom = padding.calculateBottomPadding(),
        )
    }
    val picture = if (streets) rememberMapPicture(frame) else null
    // As the page comes up the run is drawn from its start to its end, and then its marks show.
    val drawn = rememberAppearing(durationMillis = 1000, easing = FastOutSlowInEasing)
    val text = description ?: stringResource(if (picture != null) Res.string.map_of_route else Res.string.route_shape)
    Box(
        Modifier.fillMaxSize()
            .then(if (onTap != null) Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onTap) else Modifier)
            .semantics { contentDescription = text },
    ) {
        Box(Modifier.fillMaxSize().keptAsPicture(unless = if (small) LocalPageMoving.current else Never)) {
            if (picture != null) MapPicture(picture)
            RouteLines(frame, route, others, rivals, lineWidth, drawn)
            if (startDot) RouteMarks(frame, route, marks, lineWidth, Modifier.graphicsLayer { alpha = ((drawn() - 0.75f) / 0.25f).coerceIn(0f, 1f) })
        }
        if (cursor != null) Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
            val at = cursor()?.let { frame.at(it, this) } ?: return@Canvas
            drawCircle(FitColors.Accent, 10.dp.toPx(), at)
            drawCircle(FitColors.White, 6.dp.toPx(), at)
        }
    }
    if (picture != null && creditBottom != null) {
        MapCredit(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = creditBottom))
    }
}

/** Where the credit has to stay: on pictures that leave the app. */
internal val LocalCreditStays = staticCompositionLocalOf { false }

/** The credit is read once each time the app is started; after that it is behind a tap, and under Licences. */
private object CreditSeen {
    var yes by mutableStateOf(false)
}

/**
 * Whose data the map is drawn from. OpenStreetMap's guidelines let it fade after five seconds while it stays easy to find: with
 * [again], a small "i" brings it back.
 */
@Composable
internal fun MapCredit(modifier: Modifier = Modifier, again: Boolean = false) {
    val stays = LocalCreditStays.current
    val links = LocalUriHandler.current
    var asked by remember { mutableStateOf(false) }
    if (!stays) {
        LaunchedEffect(Unit) {
            delay(READ_FOR)
            CreditSeen.yes = true
        }
        LaunchedEffect(asked) {
            if (asked) {
                delay(READ_FOR)
                asked = false
            }
        }
    }
    val shown = stays || asked || !CreditSeen.yes
    val there by animateFloatAsState(if (shown) 1f else 0f)
    if (there > 0f) {
        Text(
            MapStyle.CREDIT, modifier.graphicsLayer { alpha = there }.then(if (again && shown) Modifier.clickable { runCatching { links.openUri(MapStyle.CREDIT_URL) } } else Modifier.clearAndSetSemantics { }),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal),
            color = FitColors.Muted,
        )
    } else if (again) {
        val about = stringResource(Res.string.licence_streets_text)
        Text(
            "i",
            modifier.clip(CircleShape).background(MapColors.Block.copy(alpha = 0.7f)).clickable { asked = true }.size(24.dp).wrapContentSize().semantics { contentDescription = about },
            style = MaterialTheme.typography.labelMedium, color = FitColors.Muted,
        )
    }
}

private const val READ_FOR = 5_000L

/**
 * Drawn once and then moved or faded as one picture: lines of hundreds of points would be drawn anew in each frame while
 * one page gives way to the next. Not while [unless]: for the many small ones of a list going by, keeping each costs
 * more than drawing it.
 */
private fun Modifier.keptAsPicture(unless: () -> Boolean = Never) =
    graphicsLayer { compositingStrategy = if (unless()) CompositingStrategy.Auto else CompositingStrategy.Offscreen }

private val Never = { false }

@Composable
private fun MapPicture(picture: ImageBitmap) {
    // Fades in over the plain ground, so a map that arrives late doesn't jump.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f)
    Canvas(Modifier.fillMaxSize()) {
        drawImage(picture, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = alpha)
    }
}

private fun RouteGeometry.path(frame: MapFrame, density: Density) = Path().apply {
    segments.forEach { segment ->
        segment.forEachIndexed { i, p -> frame.at(p, density).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
    }
}

/** Each stretch of the route, between pauses, measured: for drawing only so much of it. */
private fun RouteGeometry.measured(frame: MapFrame, density: Density): List<PathMeasure> = segments.map { segment ->
    PathMeasure().apply {
        setPath(Path().apply { segment.forEachIndexed { i, p -> frame.at(p, density).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }, false)
    }
}

@Composable
private fun RouteLines(frame: MapFrame, route: RouteGeometry?, others: List<RouteGeometry>, rivals: RouteGeometry?, width: Dp, drawn: () -> Float) {
    // Measured only while the route is still being drawn: true until it is whole, then false for good.
    val drawing by remember(drawn) { derivedStateOf { drawn() < 1f } }
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val line = route?.path(frame, this)
            val rest = others.map { it.path(frame, this) }
            val theirs = rivals?.path(frame, this)
            val stretches = if (drawing) route?.measured(frame, this).orEmpty() else emptyList()
            val lengths = stretches.map { it.length }
            val total = lengths.sum()
            val part = Path()
            val stroke = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            // A dark edge keeps the line readable over busy streets.
            val casing = Stroke((width * 2).toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                rest.forEach { drawPath(it, FitColors.Accent, alpha = 0.38f, style = stroke) }
                theirs?.let { drawPath(it, FitColors.White, style = stroke) }
                if (line != null) {
                    val p = drawn()
                    val shown = if (p >= 1f || total <= 0f) {
                        line
                    } else {
                        part.reset()
                        var left = total * p
                        stretches.forEachIndexed { i, stretch ->
                            if (left > 0f) stretch.getSegment(0f, minOf(left, lengths[i]), part, true)
                            left -= lengths[i]
                        }
                        part
                    }
                    drawPath(shown, MapColors.Block, style = casing)
                    drawPath(shown, FitColors.Accent, style = stroke)
                }
            }
        },
    )
}

/** The kilometres, and where it started. */
@Composable
private fun RouteMarks(frame: MapFrame, route: RouteGeometry?, marks: List<RouteMark>, width: Dp, modifier: Modifier = Modifier) {
    if (route == null) return
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = markStyle()
    Canvas(modifier.fillMaxSize()) {
        marks.forEach { m ->
            val at = frame.at(m.at, density)
            val laid = measurer.measure(m.label, style)
            drawCircle(FitColors.OnAccent, maxOf(11.dp.toPx(), laid.size.width / 2f + 4.dp.toPx()), at)
            drawText(laid, topLeft = at - Offset(laid.size.width / 2f, laid.size.height / 2f))
        }
        dot(frame.at(route.start, density), FitColors.White, width)
    }
}

@Composable
internal fun markStyle(): TextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = FitColors.White)

private fun DrawScope.dot(at: Offset, color: Color, line: Dp) {
    val r = (line * 1.3f).toPx()
    drawCircle(MapColors.Block, r + 2.5.dp.toPx(), at)
    drawCircle(color, r, at)
}
