package io.fitplatform.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.map_of_route
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.CameraConstraints
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.StyleLoadState
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.material3.DisappearingCompassButton
import org.maplibre.compose.material3.DisappearingScaleBar
import org.maplibre.compose.material3.ExpandingAttributionButton
import org.maplibre.compose.material3.ZoomButtons
import org.maplibre.compose.map.MapState
import org.maplibre.compose.overlay.LocalViewportInsets
import org.maplibre.compose.overlay.MapOverlay
import org.maplibre.compose.overlay.MaplibreLogo
import org.maplibre.compose.overlay.attributions
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.DpPadding
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.MultiLineString
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.Position
import kotlin.time.Duration.Companion.seconds

/**
 * Map styles from OpenFreeMap (openfreemap.org): free, no account or key, OpenStreetMap data.
 * MapLibre shows the attribution they require. The public service promises no uptime, so the
 * screen shows the drawn route shape whenever a map can't load (offline included).
 */
internal object MapStyles {
    const val DARK = "https://tiles.openfreemap.org/styles/dark"
    const val LIGHT = "https://tiles.openfreemap.org/styles/positron"
}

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
enum class MapStatus { LOADING, READY, FAILED }

/** How long the map may take before the screen says it isn't available. */
private val MAP_PATIENCE = 8.seconds

/**
 * The route on a map once the map has loaded, and the drawn [RouteShape] until then. The map keeps
 * trying underneath, so it replaces the shape as soon as a connection is back. MapLibre retries a
 * style it can't fetch without reporting a failure, so "unavailable" in [onStatus] means failed, or
 * still not loaded after [MAP_PATIENCE].
 *
 * [interactive] off: the map stays still (so the list around it scrolls), a tap calls [onTap], and
 * the map credit goes to [onAttributions] for the caller to show beside the map (MapLibre's own
 * credit button only folds away once the map moves).
 */
@Composable
fun RouteView(
    route: RouteGeometry,
    points: List<Pair<Double, Double>?>,
    cursor: Int?,
    interactive: Boolean,
    modifier: Modifier = Modifier,
    viewportInsets: PaddingValues = PaddingValues(0.dp),
    onTap: () -> Unit = {},
    onAttributions: (List<String>) -> Unit = {},
    onStatus: (status: MapStatus, unavailable: Boolean) -> Unit = { _, _ -> },
) {
    var status by remember { mutableStateOf(MapStatus.LOADING) }
    var waitedLong by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        if (status == MapStatus.LOADING) {
            delay(MAP_PATIENCE)
            waitedLong = true
        }
    }
    val unavailable = status == MapStatus.FAILED || (status == MapStatus.LOADING && waitedLong)
    LaunchedEffect(status, unavailable) { onStatus(status, unavailable) }

    Box(modifier) {
        if (status != MapStatus.FAILED) {
            RouteMap(
                route = route,
                cursorPoint = cursor?.let { points.getOrNull(it) },
                interactive = interactive,
                onStatus = { status = it },
                modifier = Modifier.matchParentSize(),
                viewportInsets = viewportInsets,
                onTap = onTap,
                onAttributions = onAttributions,
            )
        }
        if (status != MapStatus.READY) {
            RouteShape(
                points,
                cursor,
                Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(viewportInsets),
            )
        }
    }
}

@Composable
private fun RouteMap(
    route: RouteGeometry,
    cursorPoint: Pair<Double, Double>?,
    interactive: Boolean,
    onStatus: (MapStatus) -> Unit,
    modifier: Modifier,
    viewportInsets: PaddingValues,
    onTap: () -> Unit,
    onAttributions: (List<String>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val line = colors.primary
    val ring = colors.surfaceContainer
    val finish = colors.onSurface
    val lines = remember(route) {
        GeoJsonData.Features(MultiLineString(route.segments.map { seg -> seg.map { it.position() } }))
    }
    val startData = remember(route) { GeoJsonData.Features(Point(route.start.position())) }
    val finishData = remember(route) { GeoJsonData.Features(Point(route.finish.position())) }
    val cursorData = remember(cursorPoint) { cursorPoint?.let { GeoJsonData.Features(Point(it.position())) } }

    val state = rememberMapState(
        baseStyle = BaseStyle.Uri(if (dark) MapStyles.DARK else MapStyles.LIGHT),
        initialCameraPosition = CameraPosition(
            center = Position(longitude = (route.west + route.east) / 2, latitude = (route.south + route.north) / 2),
            zoom = 12.0,
        ),
    ) {
        // Drawn in order: a surface-coloured casing keeps the line readable over busy streets.
        val path = rememberGeoJsonSource(lines)
        LineLayer(
            id = "route-casing", source = path, color = const(ring), width = const(7.dp),
            cap = const(LineCap.Round), join = const(LineJoin.Round),
        )
        LineLayer(
            id = "route", source = path, color = const(line), width = const(4.dp),
            cap = const(LineCap.Round), join = const(LineJoin.Round),
        )
        CircleLayer(
            id = "finish", source = rememberGeoJsonSource(finishData),
            color = const(finish), radius = const(5.dp), strokeColor = const(ring), strokeWidth = const(2.dp),
        )
        CircleLayer(
            id = "start", source = rememberGeoJsonSource(startData),
            color = const(line), radius = const(5.dp), strokeColor = const(ring), strokeWidth = const(2.dp),
        )
        if (cursorData != null) {
            val cursor = rememberGeoJsonSource(cursorData)
            CircleLayer(
                id = "cursor", source = cursor,
                color = const(finish), radius = const(7.dp), strokeColor = const(ring), strokeWidth = const(2.dp),
            )
            CircleLayer(id = "cursor-dot", source = cursor, color = const(line), radius = const(3.5.dp))
        }
    }

    LaunchedEffect(state, route, interactive) {
        state.fitCameraToBounds(
            BoundingBox(west = route.west, south = route.south, east = route.east, north = route.north),
            // Full screen: clear of the zoom buttons on the end edge.
            CameraFit(fitPadding = if (interactive) DpPadding(64.dp, 48.dp, 64.dp, 56.dp) else DpPadding(28.dp, 28.dp, 28.dp, 36.dp)),
        )
    }
    val status = when (state.style.loadState) {
        is StyleLoadState.Ready -> MapStatus.READY
        is StyleLoadState.Failed -> MapStatus.FAILED
        else -> MapStatus.LOADING
    }
    LaunchedEffect(status) { onStatus(status) }
    val attributions = if (status == MapStatus.READY) state.style.attributions() else emptyList()
    LaunchedEffect(attributions) { onAttributions(attributions) }
    val description = stringResource(Res.string.map_of_route)

    MaplibreMap(
        modifier = modifier.semantics { contentDescription = description },
        state = state,
        viewportInsets = viewportInsets,
        cameraConstraints = remember { CameraConstraints { maxZoom = 18.0 } },
        interactions = if (interactive) {
            MapInteractions.Standard
        } else {
            MapInteractions(MapInteractions.None) {
                callbacks { click { onEvent { onTap(); ClickResult.Consume } } }
            }
        },
        overlay = {
            if (interactive) {
                FullControls(state)
            } else {
                Box(Modifier.fillMaxSize().padding(MapOverlay.Spacing)) { Logo(Modifier.align(Alignment.BottomStart)) }
            }
        },
    )
}

/** The route map over the whole screen, free to pan and zoom. */
@Composable
fun FullScreenRouteMap(
    route: RouteGeometry,
    points: List<Pair<Double, Double>?>,
    cursor: Int?,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val safe = WindowInsets.safeDrawing.asPaddingValues()
            val ltr = LocalLayoutDirection.current
            Box(Modifier.fillMaxSize()) {
                RouteView(
                    route = route,
                    points = points,
                    cursor = cursor,
                    interactive = true,
                    modifier = Modifier.fillMaxSize(),
                    // Keeps the map's own controls clear of the close button and system bars.
                    viewportInsets = PaddingValues(
                        start = safe.calculateStartPadding(ltr),
                        top = safe.calculateTopPadding() + 64.dp,
                        end = safe.calculateEndPadding(ltr),
                        bottom = safe.calculateBottomPadding(),
                    ),
                )
                FilledTonalIconButton(
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).testTag(TestTags.MAP_CLOSE),
                ) { Icon(FitIcons.Close, contentDescription = stringResource(Res.string.map_close)) }
            }
        }
    }
}

/**
 * MapLibre's Material3Full overlay, rebuilt for one change: [Logo]. The stock one puts the logo 8dp off the
 * bottom, so the screen edge cut its tap area to 43dp.
 */
@Composable
private fun FullControls(state: MapState) {
    val insets = LocalViewportInsets.current
    Box(
        Modifier.fillMaxSize()
            .padding(insets)
            .consumeWindowInsets(insets)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(MapOverlay.Spacing),
    ) {
        DisappearingScaleBar(
            metersPerDp = { state.viewport?.metersPerDpAtCenter ?: 0.0 },
            zoom = { state.cameraPosition.zoom },
            modifier = Modifier.align(Alignment.TopStart),
        )
        DisappearingCompassButton(modifier = Modifier.align(Alignment.TopEnd))
        ZoomButtons(Modifier.align(Alignment.CenterEnd))
        Logo(Modifier.align(Alignment.BottomStart))
        ExpandingAttributionButton(Modifier.align(Alignment.BottomEnd))
    }
}

/** MapLibre's 23dp-high logo, a link to its website, laid out at the 48dp a tap target needs. */
@Composable
private fun Logo(modifier: Modifier) = MaplibreLogo(modifier.minimumInteractiveComponentSize())
