package io.fitplatform.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.fitplatform.shared.streets.AreaLayers
import io.fitplatform.shared.streets.TerritoryState
import io.fitplatform.shared.ui.fullScreenDialog
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TopPill
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.map_of_route
import io.fitplatform.shared.resources.map_shape_only
import io.fitplatform.shared.resources.map_zoom_in
import io.fitplatform.shared.resources.map_zoom_out
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.Anchor
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.CameraConstraints
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.StyleLoadState
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.overlay.MapOverlayScope
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.DpPadding
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.MultiLineString
import org.maplibre.spatialk.geojson.Position
import kotlin.time.Duration.Companion.seconds

/** A recorded route as map geometry, points as (latitude, longitude). */
data class RouteGeometry(
    /** Stretches of continuous GPS, broken where the recording has a gap; each has 2+ points. */
    val segments: List<List<Pair<Double, Double>>>,
    val start: Pair<Double, Double>,
    val finish: Pair<Double, Double>,
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double,
) {
    companion object {
        /** Null when there is nothing to draw: fewer than two GPS points in one stretch. */
        fun of(points: List<Pair<Double, Double>?>): RouteGeometry? {
            val segments = ArrayList<List<Pair<Double, Double>>>()
            var current = ArrayList<Pair<Double, Double>>()
            for (p in points) {
                if (p != null) {
                    current += p
                    continue
                }
                if (current.size >= 2) segments += current
                current = ArrayList()
            }
            if (current.size >= 2) segments += current
            if (segments.isEmpty()) return null
            val fixes = points.filterNotNull()
            return RouteGeometry(
                segments = segments,
                start = fixes.first(),
                finish = fixes.last(),
                south = fixes.minOf { it.first },
                west = fixes.minOf { it.second },
                north = fixes.maxOf { it.first },
                east = fixes.maxOf { it.second },
            )
        }
    }
}

private fun Pair<Double, Double>.position() = Position(longitude = second, latitude = first)

/** Where the map is: still loading (or waiting for a connection), drawn, or failed for good. */
private enum class MapStatus { LOADING, READY, FAILED }

/** How long the map may take before the screen says it isn't available. */
private val MAP_PATIENCE = 8.seconds

/**
 * The route's map over the whole screen, free to pan and zoom, with [title] and the run's main numbers on it. Without a
 * [route], [others] are the lines: many runs, fainter, opening on [bounds].
 */
@Composable
fun FullScreenRouteMap(
    route: RouteGeometry?,
    marks: List<RouteMark>,
    cursor: Pair<Double, Double>?,
    title: String?,
    stats: List<StatValue>,
    onClose: () -> Unit,
    others: List<RouteGeometry> = emptyList(),
    bounds: MapBounds? = null,
    /** [others] at full strength: streets, not runs over each other. */
    strong: Boolean = false,
    /** Whether [route] is a run, which starts somewhere; not for a set of streets. */
    startDot: Boolean = true,
    /** What other people have, in white. */
    rivals: RouteGeometry? = null,
) {
    val shown = bounds ?: route?.let { MapBounds(it.south, it.west, it.north, it.east) } ?: MapBounds.around(others) ?: return
    Dialog(onDismissRequest = onClose, properties = fullScreenDialog()) {
        Box(Modifier.fillMaxSize().background(MapColors.Block)) {
            var status by remember { mutableStateOf(MapStatus.LOADING) }
            var waitedLong by remember { mutableStateOf(false) }
            // MapLibre retries a style it can't fetch without reporting a failure, so too long is as good as failed.
            LaunchedEffect(status) {
                if (status == MapStatus.LOADING) {
                    delay(MAP_PATIENCE)
                    waitedLong = true
                }
            }
            val state = rememberRouteMapState(route, others, rivals, shown, strong) { status = it }
            if (status != MapStatus.READY) {
                RoutePicture(
                    route, Modifier.fillMaxSize(), others = others, rivals = rivals, bounds = shown, padding = FullScreenEdges,
                    lineWidth = if (route == null || !startDot) 3.dp else 5.dp, startDot = startDot, marks = marks, cursor = { cursor }, streets = false,
                )
            }
            if (status != MapStatus.FAILED) LiveMap(state, route, marks, cursor, startDot)
            Row(
                Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RoundButton(FitIcons.Close, stringResource(Res.string.map_close), onClose, Modifier.testTag(TestTags.MAP_CLOSE))
                if (title != null) TopPill(title)
            }
            Column(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp).widthIn(max = 560.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (status == MapStatus.READY) {
                    ZoomButtons(state)
                    MapCredit(Modifier.align(Alignment.Start).padding(start = 6.dp), again = true)
                }
                if (status == MapStatus.FAILED || (status == MapStatus.LOADING && waitedLong)) {
                    TopPill(stringResource(Res.string.map_shape_only), Modifier.align(Alignment.CenterHorizontally))
                }
                if (stats.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().background(FitColors.Ground, MaterialTheme.shapes.large).padding(horizontal = 22.dp, vertical = 16.dp)) {
                        StatGrid(stats, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

/** The map during a run: it follows [here], and [route] grows on it, over the [way] to follow. */
@Composable
internal fun LiveRunMap(route: RouteGeometry?, here: Pair<Double, Double>, /** False while the place is only roughly known. */ exact: Boolean, modifier: Modifier = Modifier, way: RouteGeometry? = null, /** Who is raced. */ other: Pair<Double, Double>? = null, /** Whose each part of town is. */ board: TerritoryState? = null) {
    val ahead = remember(way) { listOfNotNull(way).lines() }
    val lines = remember(route) { listOfNotNull(route).lines() }
    val state = rememberMapState(
        baseStyle = remember { BaseStyle.Json(MapStyle.NAMED) },
        initialCameraPosition = remember { CameraPosition(center = here.position(), zoom = if (exact) CLOSE else AROUND) },
    ) {
        if (board != null) Anchor.Below(MapStyle.FIRST_NAMES) { AreaLayers(board, quiet = true) }
        val wayPath = rememberGeoJsonSource(ahead)
        LineLayer(
            id = "way", source = wayPath, color = const(FitColors.White), width = const(4.dp), opacity = const(0.8f),
            cap = const(LineCap.Round), join = const(LineJoin.Round),
        )
        val path = rememberGeoJsonSource(lines)
        LineLayer(
            id = "run-casing", source = path, color = const(MapColors.Block), width = const(10.dp),
            cap = const(LineCap.Round), join = const(LineJoin.Round),
        )
        LineLayer(
            id = "run", source = path, color = const(FitColors.Accent), width = const(5.dp),
            cap = const(LineCap.Round), join = const(LineJoin.Round),
        )
    }
    LaunchedEffect(here, exact) { state.animateCamera(CameraUpdate(center = here.position(), zoom = if (exact) CLOSE else AROUND)) }
    val description = stringResource(Res.string.map_of_route)
    MaplibreMap(
        modifier = modifier.semantics { contentDescription = description },
        state = state,
        cameraConstraints = remember { CameraConstraints { maxZoom = 18.0 } },
        interactions = MapInteractions.None,
        overlay = {
            if (other != null) Dot(other, 20.dp, 4.dp, edge = false)
            if (exact) Dot(here, 22.dp, 4.dp, edge = true)
            MapCredit(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 8.dp), again = true)
        },
    )
}

/** Clear of the buttons on top and the numbers below. */
private val FullScreenEdges = androidx.compose.foundation.layout.PaddingValues(start = 40.dp, top = 130.dp, end = 40.dp, bottom = 220.dp)

@Composable
private fun ZoomButtons(state: MapState) {
    val scope = rememberCoroutineScope()
    fun zoom(by: Double) {
        scope.launch { state.animateCamera(CameraUpdate(zoom = state.cameraPosition.zoom + by)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundButton(FitIcons.Plus, stringResource(Res.string.map_zoom_in), { zoom(1.0) })
        RoundButton(FitIcons.Minus, stringResource(Res.string.map_zoom_out), { zoom(-1.0) })
    }
}

internal fun List<RouteGeometry>.lines() = GeoJsonData.Features(MultiLineString(flatMap { r -> r.segments.map { seg -> seg.map { it.position() } } }))

@Composable
private fun rememberRouteMapState(route: RouteGeometry?, others: List<RouteGeometry>, rivals: RouteGeometry?, shown: MapBounds, strong: Boolean, onStatus: (MapStatus) -> Unit): MapState {
    val lines = remember(route) { route?.let { listOf(it).lines() } }
    val theirs = remember(rivals) { rivals?.let { listOf(it).lines() } }
    val faint = remember(others) { others.takeIf { it.isNotEmpty() }?.lines() }
    val state = rememberMapState(
        baseStyle = remember { BaseStyle.Json(MapStyle.NAMED) },
        initialCameraPosition = CameraPosition(
            center = Position(longitude = (shown.west + shown.east) / 2, latitude = (shown.south + shown.north) / 2),
            zoom = 12.0,
        ),
    ) {
        if (faint != null) {
            // Where many runs went the same way, the lines add up to a stronger orange.
            LineLayer(
                id = "others", source = rememberGeoJsonSource(faint), color = const(FitColors.Accent), opacity = const(if (strong) 1f else 0.38f),
                width = const(3.dp), cap = const(LineCap.Round), join = const(LineJoin.Round),
            )
        }
        if (theirs != null) {
            LineLayer(
                id = "rivals", source = rememberGeoJsonSource(theirs), color = const(FitColors.White),
                width = const(3.dp), cap = const(LineCap.Round), join = const(LineJoin.Round),
            )
        }
        if (lines != null) {
            // A dark edge keeps the line readable over busy streets.
            val path = rememberGeoJsonSource(lines)
            LineLayer(
                id = "route-casing", source = path, color = const(MapColors.Block), width = const(10.dp),
                cap = const(LineCap.Round), join = const(LineJoin.Round),
            )
            LineLayer(
                id = "route", source = path, color = const(FitColors.Accent), width = const(5.dp),
                cap = const(LineCap.Round), join = const(LineJoin.Round),
            )
        }
    }
    LaunchedEffect(state, shown) {
        state.fitCameraToBounds(
            BoundingBox(west = shown.west, south = shown.south, east = shown.east, north = shown.north),
            CameraFit(fitPadding = DpPadding(40.dp, 130.dp, 40.dp, 220.dp)),
        )
    }
    val status = when (state.style.loadState) {
        is StyleLoadState.Ready -> MapStatus.READY
        is StyleLoadState.Failed -> MapStatus.FAILED
        else -> MapStatus.LOADING
    }
    LaunchedEffect(status) { onStatus(status) }
    return state
}

@Composable
private fun LiveMap(state: MapState, route: RouteGeometry?, marks: List<RouteMark>, cursor: Pair<Double, Double>?, startDot: Boolean) {
    val description = stringResource(Res.string.map_of_route)
    MaplibreMap(
        modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
        state = state,
        cameraConstraints = remember { CameraConstraints { maxZoom = 18.0 } },
        interactions = MapInteractions.Standard,
        overlay = {
            marks.forEach { KilometreMark(it) }
            route?.takeIf { startDot }?.let { Dot(it.start, 16.dp, 2.5.dp, edge = false) }
            cursor?.let { Dot(it, 20.dp, 4.dp, edge = true) }
        },
    )
}

@Composable
private fun MapOverlayScope.KilometreMark(mark: RouteMark) {
    Box(
        Modifier.placedAt(mark.at.position(), Alignment.Center).size(24.dp).background(FitColors.OnAccent, CircleShape).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(mark.label, style = markStyle(), softWrap = false) }
}

/** White: the start, with a dark ring, or the moment picked on a chart, with an orange one ([edge]). */
@Composable
internal fun MapOverlayScope.Dot(at: Pair<Double, Double>, size: Dp, ring: Dp, edge: Boolean) {
    Box(
        Modifier.placedAt(at.position(), Alignment.Center).size(size)
            .background(if (edge) FitColors.Accent else MapColors.Block, CircleShape).padding(ring).background(FitColors.White, CircleShape),
    )
}

/** How near the map is while recording, and while the place is only roughly known. */
private const val CLOSE = 15.5
private const val AROUND = 14.0
