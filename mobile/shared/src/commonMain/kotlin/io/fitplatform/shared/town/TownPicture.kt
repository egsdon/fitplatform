package io.fitplatform.shared.town

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.streets.LooseStreetDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.SignState
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.StreetSign
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.signType
import io.fitplatform.shared.activities.MapCredit
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.StillMaps
import io.fitplatform.shared.activities.remembered
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.area_threat
import io.fitplatform.shared.resources.sign_tonight
import io.fitplatform.shared.resources.streets_days_left
import io.fitplatform.shared.resources.town_picture
import io.fitplatform.shared.streets.colorOf
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.layers.Anchor
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.map.MapSnapshotter
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.GeoJsonSource
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.MaplibreComposable
import org.maplibre.spatialk.geojson.MultiLineString
import org.maplibre.spatialk.geojson.Position
import kotlin.math.roundToInt

/** The town of [shape] as [frame] sees it. */
internal data class TownView(val frame: TiltedFrame, val shape: TownShape)

/** The town from above with its houses, its held streets lying between them: still pictures of the map. */
internal object TownPictures : StillMaps<TownView>(3_000_000L) {
    /** What the picture being made shows: its layers are put together anew for each. */
    private var drawing by mutableStateOf<TownShape?>(null)

    override fun open() = DefaultMapRuntime.instance.createSnapshotter(BaseStyle.Json(MapStyle.TOWN)) { drawing?.let { HeldStreets(it) } }

    override suspend fun MapSnapshotter.draw(of: TownView, density: Density): ImageBitmap {
        drawing = of.shape
        return capture(of.frame.size) {
            cameraPosition = CameraPosition(center = Position(longitude = of.frame.longitude, latitude = of.frame.latitude), zoom = of.frame.zoom, bearing = of.frame.bearing, pitch = TiltedFrame.PITCH)
            this.density = density
        }
    }
}

@Composable
@MaplibreComposable
private fun HeldStreets(shape: TownShape) = Anchor.Below(MapStyle.HOUSES) {
    shape.others.filter { it.lines.isNotEmpty() }.sortedBy { it.slot }.forEachIndexed { i, o -> Streets("other$i", source(o.lines), colorOf(o.slot), OTHERS) }
    val mine = source(shape.mine)
    val loose = source(shape.loose)
    Glow("mine-glow", mine, TownColors.Yours, 0.45f)
    Glow("often-glow", source(shape.often), TownColors.Yours, 0.8f)
    Glow("loose-glow", loose, TownColors.Lamp, 0.6f)
    Streets("mine", mine, TownColors.Yours, MINE)
    Streets("loose", loose, TownColors.Lamp, MINE)
}

@Composable
private fun source(lines: List<StreetLine>): GeoJsonSource =
    rememberGeoJsonSource(remember(lines) { GeoJsonData.Features(MultiLineString(lines.filter { it.size > 1 }.map { l -> l.map { (lat, lng) -> Position(longitude = lng, latitude = lat) } })) })

@Composable
@MaplibreComposable
private fun Streets(id: String, source: GeoJsonSource, color: Color, width: Dp) =
    LineLayer(id = id, source = source, color = const(color), width = const(width), cap = const(LineCap.Round), join = const(LineJoin.Round))

@Composable
@MaplibreComposable
private fun Glow(id: String, source: GeoJsonSource, color: Color, opacity: Float) =
    LineLayer(id = id, source = source, color = const(color), opacity = const(opacity), width = const(14.dp), blur = const(10.dp), cap = const(LineCap.Round), join = const(LineJoin.Round))

private val OTHERS = 3.dp
private val MINE = 3.5.dp

/** The sky with its words over the ground, and [over] on top of both. The sky grows with the words. */
@Composable
internal fun UnderTheSky(words: @Composable ColumnScope.() -> Unit, ground: @Composable BoxScope.(DpSize) -> Unit, over: @Composable BoxScope.(DpSize) -> Unit = {}) {
    val high = heroHeight(0.62f)
    BoxWithConstraints(Modifier.fillMaxWidth().background(MapColors.Block)) {
        val size = DpSize(maxWidth, high * (1 - SKY) + MEET)
        Layout(
            content = {
                Box(Modifier.clipToBounds()) { ground(size) }
                Box {
                    SkyScene(
                        SkyHills.plain(0.5f),
                        Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                            drawContent()
                            drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = this.size.height - MEET.toPx(), endY = this.size.height), blendMode = BlendMode.DstIn)
                        },
                        wordsDownTo = MEET,
                    )
                    Column(Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth().heightIn(min = high * SKY).padding(start = 22.dp, end = 22.dp, top = pageTopPadding(), bottom = MEET + TREES), content = words)
                }
                Box { over(size) }
            },
        ) { (ground, sky, over), constraints ->
            val wide = constraints.maxWidth
            val under = Constraints.fixed(wide, size.height.roundToPx())
            val s = sky.measure(Constraints(minWidth = wide, maxWidth = wide))
            val from = s.height - MEET.roundToPx()
            val g = ground.measure(under)
            val o = over.measure(under)
            layout(wide, from + g.height) {
                g.place(0, from)
                s.place(0, 0)
                o.place(0, from)
            }
        }
    }
}

/** The sky's share of the page's top, and how much of it goes over into the ground. */
private const val SKY = 0.42f
private val MEET = 36.dp

/** The words end above the treetops. */
private val TREES = 34.dp

/**
 * Your streets under the evening sky, with the [signs] of those about to go, and the [loop] for today over them. The
 * drawn streets are there at once; the map's picture with its houses comes in over them once it can be had, and once
 * the page is [settled] on what to look at.
 */
@Composable
internal fun TownTop(shape: TownShape, signs: List<LooseStreetDto>, loop: RouteGeometry?, settled: Boolean, onStreet: (String) -> Unit, onMap: () -> Unit, words: @Composable ColumnScope.() -> Unit) {
    @Composable
    fun frame(size: DpSize): TiltedFrame? = remember(shape, signs.map { it.name }, size) {
        // Half a sign beside each spot, and a whole one above it.
        shape.places(signs).takeIf { it.isNotEmpty() }?.let { TiltedFrame.over(it, size, TiltedFrame.Room(84.dp, 92.dp, 84.dp, PanelOverlap + 26.dp)) }
    }
    UnderTheSky(
        words,
        ground = { size -> frame(size)?.let { Ground(shape, it, loop, settled, onMap) } },
        over = { size -> frame(size)?.let { Hanging(shape, it, signs, onStreet) } },
    )
}

/** Where a run went, over the streets as they are after it; without a [shape] over the map alone. */
@Composable
internal fun RunOverTown(shape: TownShape?, run: RouteGeometry, settled: Boolean, words: @Composable ColumnScope.() -> Unit) = UnderTheSky(
    words,
    ground = { size ->
        val frame = remember(run, size) { TiltedFrame.around(run.segments.flatten(), size, TiltedFrame.Room(30.dp, 52.dp, 30.dp, PanelOverlap + 30.dp)) }
        Ground(shape ?: TownShape.Empty, frame, run, settled, onMap = null)
    },
)

/** The streets as drawn on [frame], worked out beside the page. */
@Composable
private fun drawn(shape: TownShape, frame: TiltedFrame): TownDrawing? =
    produceState<TownDrawing?>(null, shape, frame) { value = withContext(Dispatchers.Default) { TownDrawing.of(shape, frame) } }.value

@Composable
private fun BoxScope.Ground(shape: TownShape, frame: TiltedFrame, loop: RouteGeometry?, settled: Boolean, onMap: (() -> Unit)?) {
    val streets = drawn(shape, frame)
    val view = remember(shape, frame) { TownView(frame, shape) }
    val picture = if (settled) TownPictures.remembered(view) else null
    val there = remember(view) { Animatable(if (picture != null) 1f else 0f) }
    LaunchedEffect(picture) { if (picture != null) there.animateTo(1f, tween(500)) }
    val text = stringResource(Res.string.town_picture)
    Spacer(
        Modifier.fillMaxSize().testTag(TestTags.TOWN_PICTURE)
            .then(if (onMap != null) Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onMap).semantics { contentDescription = text } else Modifier)
            .drawWithCache {
                val all = streets?.all?.path(density)
                val others = streets?.others.orEmpty().map { colorOf(it.slot) to it.lines.path(density) }
                val mine = streets?.mine?.path(density)
                val often = streets?.often?.path(density)
                val loose = streets?.loose?.path(density)
                onDrawBehind {
                    if (there.value < 1f && mine != null) {
                        fun line(path: Path?, color: Color, width: Dp, alpha: Float = 1f) { if (path != null) drawPath(path, color, alpha, Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                        line(all, TownColors.Nobody, 2.dp)
                        others.forEach { (color, path) -> line(path, color, OTHERS) }
                        line(mine, TownColors.Yours, 12.dp, 0.14f)
                        line(often, TownColors.Yours, 12.dp, 0.2f)
                        line(loose, TownColors.Lamp, 12.dp, 0.2f)
                        line(mine, TownColors.Yours, MINE)
                        line(loose, TownColors.Lamp, MINE)
                    }
                    if (picture != null) drawImage(picture, alpha = there.value)
                }
            },
    )
    if (loop != null) Way(loop, frame)
    if (picture != null) MapCredit(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 22.dp, bottom = PanelOverlap + 6.dp))
}

/** The loop to run, drawn once from its start to its end. */
@Composable
private fun Way(loop: RouteGeometry, frame: TiltedFrame) {
    val gone = remember(loop) { Animatable(0f) }
    LaunchedEffect(loop) { gone.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    val lines = remember(loop, frame) { TownDrawing.onScreen(loop.segments, frame) }
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val whole = lines.path(density)
            val length = PathMeasure().apply { setPath(whole, false) }.length
            val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                // One line in view is the usual case; one that leaves and comes back is there as a whole.
                val path = if (gone.value >= 1f) whole else if (lines.size != 1) return@onDrawBehind else Path().also { PathMeasure().apply { setPath(whole, false) }.getSegment(0f, length * gone.value, it, true) }
                drawPath(path, FitColors.White, style = stroke)
            }
        },
    )
}

private fun List<List<Offset>>.path(density: Float) = Path().also { p ->
    forEach { line -> line.forEachIndexed { i, o -> if (i == 0) p.moveTo(o.x * density, o.y * density) else p.lineTo(o.x * density, o.y * density) } }
}

/** The signs over their streets, and the others' names over theirs where there is room. */
@Composable
private fun Hanging(shape: TownShape, frame: TiltedFrame, signs: List<LooseStreetDto>, onStreet: (String) -> Unit) {
    val names = drawn(shape, frame)?.others.orEmpty().filter { it.spot != null && it.slot < TownColors.Others.size }.sortedBy { it.slot }
    /** Where a sign's street is, and the spot on the sign that hangs over it. */
    var stems by remember { mutableStateOf(emptyList<Pair<Offset, Offset>>()) }
    Layout(
        content = {
            signs.forEach { l -> StreetSign(l.name, SignState.Loose, Modifier.testTag(TestTags.TOWN_SIGN), why = looseWhy(l), onClick = { onStreet(l.name) }) }
            names.forEach { o -> Text(o.name, Modifier.widthIn(max = 120.dp).background(TownColors.Ink.copy(alpha = 0.72f), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp), color = colorOf(o.slot), style = signType().why, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        Modifier.fillMaxSize().drawBehind {
            stems.forEach { (street, sign) ->
                drawLine(TownColors.Lamp, street, sign, 1.5.dp.toPx())
                drawCircle(TownColors.Lamp, 4.dp.toPx(), street)
            }
        },
    ) { measurables, constraints ->
        val room = IntSize(constraints.maxWidth, constraints.maxHeight - PanelOverlap.roundToPx())
        val placed = measurables.map { it.measure(Constraints(maxWidth = (room.width * 0.6f).roundToInt())) }
        val spots = (signs.map { frame.at(it.lat to it.lng) } + names.map { it.spot }).map { it?.times(density) }
        val at = Signs.place(placed.map { IntSize(it.width, it.height) }, spots, room, stem = 14.dp.roundToPx())
        layout(constraints.maxWidth, constraints.maxHeight) {
            val hang = ArrayList<Pair<Offset, Offset>>()
            placed.forEachIndexed { i, p ->
                val to = at[i] ?: return@forEachIndexed
                p.place(to)
                if (i < signs.size) spots[i]?.let { spot -> hang += spot to Offset(spot.x.coerceIn(to.x.toFloat(), to.x + p.width.toFloat()), to.y + p.height * 0.7f) }
            }
            if (hang != stems) stems = hang
        }
    }
}

/** Why a street is about to be lost. */
@Composable
internal fun looseWhy(l: LooseStreetDto): String {
    val threat = l.threat
    return when {
        l.daysLeft <= 0 -> stringResource(Res.string.sign_tonight)
        threat != null -> stringResource(Res.string.area_threat, threat)
        else -> pluralStringResource(Res.plurals.streets_days_left, l.daysLeft, l.daysLeft)
    }
}
