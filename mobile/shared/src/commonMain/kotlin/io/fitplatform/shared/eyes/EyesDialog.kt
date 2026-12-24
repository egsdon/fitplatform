package io.fitplatform.shared.eyes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TopPill
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.lessMovement
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.MapCredit
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.activities.lines
import io.fitplatform.shared.film.Film
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.eyes_ahead
import io.fitplatform.shared.resources.eyes_behind
import io.fitplatform.shared.resources.eyes_place
import io.fitplatform.shared.resources.eyes_see
import io.fitplatform.shared.resources.film_replay
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.record_pause
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.fullScreenDialog
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.asNumber
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.convertToColor
import org.maplibre.compose.expressions.dsl.convertToNumber
import org.maplibre.compose.expressions.dsl.feature
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.expressions.dsl.lte
import org.maplibre.compose.expressions.value.CirclePitchAlignment
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.FillExtrusionLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.CameraConstraints
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.RenderOptions
import org.maplibre.compose.map.TileLodOptions
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.VectorSource
import org.maplibre.compose.sources.getBaseSource
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position

/** All that is worked out before one can look around: thousands of points, so never on the thread that draws. */
private class EyesScene(val run: EyesRun, held: List<String>) {
    val way = listOfNotNull(RouteGeometry.of(run.way.line)).lines()

    /** The streets this runner holds. */
    val yours = held.mapNotNull { RouteGeometry.of(EyesTown.steady(decodePolyline(it))) }.takeIf { it.isNotEmpty() }?.lines()
    val posts = GeoJsonData.JsonString(EyesTown.posts(run.way))
    val lights = GeoJsonData.JsonString(EyesTown.lights(run.way))
    val pools = GeoJsonData.JsonString(EyesTown.pools(run.way))
    val sky = GeoJsonData.JsonString(EyesTown.sky(run.way, 0.0))
}

/** [mine] again, seen from the street, beside [friend] called [name] when there is one. Being tried: see `Features`. */
@Composable
internal fun EyesDialog(mine: Film, units: UnitSystem, onClose: () -> Unit, friend: Film? = null, name: String = "") {
    val streets = koinInject<StreetsRepository>()
    val scene by produceState<EyesScene?>(null, mine, friend) {
        val held = streets.observe().first()?.territory?.held.orEmpty()
        value = withContext(Dispatchers.Default) { EyesRun.of(mine, friend)?.let { EyesScene(it, held) } }
        if (value == null) onClose()
    }
    Dialog(onDismissRequest = onClose, properties = fullScreenDialog()) {
        Box(Modifier.fillMaxSize().background(EyesTown.Top).testTag(TestTags.EYES)) {
            scene?.let { Eyes(it, units, name) }
            RoundButton(
                FitIcons.Close, stringResource(Res.string.map_close), onClose,
                Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun Eyes(scene: EyesScene, units: UnitSystem, name: String) {
    val run = scene.run
    val player = remember(scene) { EyesPlayer(run, playing = false) }
    // With less movement asked for, it waits until it is started.
    LaunchedEffect(player) { if (!lessMovement()) player.toggle() }
    Street(scene, player)
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Once a second of the run is often enough to read.
        val second by remember(player) { derivedStateOf { player.seconds.toInt() } }
        run.friendAt(second.toDouble())?.let { there ->
            val ahead = there - run.at(second.toDouble())
            val far = ActivityFormat.elevation(abs(ahead), units)!!.resolve()
            TopPill(stringResource(if (ahead >= 0) Res.string.eyes_ahead else Res.string.eyes_behind, name, far), Modifier.align(Alignment.TopEnd).padding(start = 80.dp, top = 10.dp, end = 16.dp))
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MapCredit(Modifier.padding(start = 6.dp), again = true)
            Column(Modifier.fillMaxWidth().background(FitColors.Ground, MaterialTheme.shapes.large).padding(horizontal = 18.dp, vertical = 14.dp)) {
                StatGrid(numbers(run.mine, second, units), style = MaterialTheme.typography.titleLarge)
                Along(player, second)
            }
        }
    }
}

@Composable
private fun numbers(film: Film, second: Int, units: UnitSystem): List<StatValue> {
    val now = film.at((second / film.seconds).toFloat())
    return listOfNotNull(
        now.meters?.let { StatValue(ActivityFormat.distance(it, units)!!.resolve(), stringResource(Res.string.detail_distance)) },
        ActivityFormat.duration(now.seconds)?.let { StatValue(it, stringResource(Res.string.detail_time)) },
        ActivityFormat.paceOrSpeedNumber(Sport.RUNNING, now.speedMps, units)?.let { StatValue(it.resolve(), ActivityFormat.paceOrSpeedUnit(Sport.RUNNING, units).resolve()) },
    )
}

/** Stop and go on, and anywhere along the run. */
@Composable
private fun Along(player: EyesPlayer, second: Int) {
    val where = stringResource(Res.string.eyes_place)
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundButton(
            if (player.playing) FitIcons.Pause else FitIcons.Play, stringResource(if (player.playing) Res.string.record_pause else Res.string.film_replay), player::toggle,
            Modifier.testTag(TestTags.EYES_PLAY),
        )
        val share = (second / player.run.seconds).toFloat()
        Box(
            Modifier.weight(1f).height(48.dp).testTag(TestTags.EYES_ALONG).pointerInput(player) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    player.seek(down.position.x / size.width)
                    drag(down.id) {
                        it.consume()
                        player.seek(it.position.x / size.width)
                    }
                }
            }.semantics {
                contentDescription = where
                progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f)
                setProgress {
                    player.seek(it)
                    true
                }
            },
            contentAlignment = Alignment.CenterStart,
        ) { FitBar(share, color = FitColors.Accent) }
    }
}

/** The map from the height of a runner's eyes, and the friend on it. */
@Composable
private fun Street(scene: EyesScene, player: EyesPlayer) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val run = scene.run
    val way = run.way
    val tall = maxHeight.value.toDouble()
    val camera = remember(way, tall) { EyesCamera(way.at(0.0).first, tall) }
    val density = LocalDensity.current.density
    fun metres(m: Double): Dp = (m / camera.metre).dp
    fun place(m: Double): CameraPosition {
        val h = way.towards(m)
        val c = way.moved(way.at(m), h.east * camera.center, h.north * camera.center)
        return CameraPosition(center = Position(longitude = c.second, latitude = c.first), zoom = EyesCamera.ZOOM, bearing = atan2(h.east, h.north) * 180 / PI, pitch = camera.pitch)
    }

    val state = rememberMapState(baseStyle = remember(camera) { BaseStyle.Json(EyesTown.style(camera.metre)) }, initialCameraPosition = remember(camera) { place(run.at(player.seconds)) }) {
        scene.yours?.let { held ->
            val yours = rememberGeoJsonSource(held)
            LineLayer("yours-glow", yours, color = const(TownColors.Yours), opacity = const(0.34f), width = const(metres(2.2)), blur = const(metres(1.6)), gapWidth = const(metres(5.2)), join = const(LineJoin.Round))
            LineLayer("yours", yours, color = const(TownColors.Yours), width = const(metres(0.22)), gapWidth = const(metres(7.0)), join = const(LineJoin.Round))
        }
        LineLayer("way", rememberGeoJsonSource(scene.way), color = const(Color(0xFFFFF1DC)), opacity = const(0.55f), width = const(metres(0.07)), join = const(LineJoin.Round))
        // The lamps go on one after another, a little ahead of the runner.
        val lamp by remember(player) { derivedStateOf { (run.at(player.seconds) / EyesTown.EACH).toInt() } }
        val lit = feature["m"].asNumber() lte const((lamp * EyesTown.EACH + 60).toFloat())
        CircleLayer(
            "pools", rememberGeoJsonSource(scene.pools), filter = lit, color = const(TownColors.Lamp), opacity = const(0.5f), blur = const(1f), radius = const(metres(6.0)),
            pitchAlignment = const(CirclePitchAlignment.Map),
        )
        val part by remember(player) { derivedStateOf { (run.at(player.seconds) / EyesTown.SKY_EACH).toInt() } }
        val sky by produceState(scene.sky, part) { if (part > 0 || value !== scene.sky) value = withContext(Dispatchers.Default) { GeoJsonData.JsonString(EyesTown.sky(way, part * EyesTown.SKY_EACH)) } }
        FillExtrusionLayer(
            "sky", rememberGeoJsonSource(sky) { maxZoom = 12 },
            color = feature["c"].convertToColor(), base = feature["l"].convertToNumber(), height = feature["h"].convertToNumber(), verticalGradient = const(false),
        )
        getBaseSource<VectorSource>("map")?.let { map ->
            val front = remember(camera) { EyesTown.front(density / camera.metre) }
            FillExtrusionLayer("houses", map, sourceLayer = "buildings", minZoom = 13f, color = const(EyesTown.House), pattern = image(front), height = feature["height"].convertToNumber(const(7f)))
        }
        FillExtrusionLayer("posts", rememberGeoJsonSource(scene.posts), color = const(EyesTown.Post), base = feature["l"].convertToNumber(), height = feature["h"].convertToNumber())
        FillExtrusionLayer(
            "lights", rememberGeoJsonSource(scene.lights), filter = lit, color = const(EyesTown.Light), base = feature["l"].convertToNumber(), height = feature["h"].convertToNumber(),
            verticalGradient = const(false),
        )
    }
    val description = stringResource(Res.string.eyes_see)
    MaplibreMap(
        modifier = Modifier.fillMaxSize().semantics { contentDescription = description }, state = state,
        // Far houses may be plainer: at this height one looks over kilometres of map.
        renderOptions = remember { RenderOptions { tileLod = TileLodOptions.Performance } },
        cameraConstraints = remember { CameraConstraints { maxZoom = 23.0; maxPitch = 89.0 } }, overlay = {},
    )
    LaunchedEffect(player.playing, camera) {
        if (!player.playing) return@LaunchedEffect snapshotFlow { player.seconds }.collect { state.setCameraPosition(place(run.at(it))) }
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            player.forward((now - last) / 1e9)
            state.setCameraPosition(place(run.at(player.seconds)))
            last = now
        }
    }
    if (run.friendAt(0.0) != null) Canvas(Modifier.fillMaxSize()) {
        val here = run.at(player.seconds)
        val there = run.friendAt(player.seconds)!!
        val (ahead, right) = way.seenFrom(here, way.beside(there, BESIDE))
        val spot = camera.spot(ahead, right, size.width, size.height) ?: return@Canvas
        val (mine, theirs) = way.towards(here) to way.towards(there)
        val turned = (atan2(theirs.east, theirs.north) - atan2(mine.east, mine.north)) * 180 / PI
        runner(run.friendSeconds(player.seconds) / EyesPlayer.SPEED * STRIDES % 1, TownColors.Others[0], turned, spot)
    }
}

/** Metres to the right of the way, so that they don't hide it. */
private const val BESIDE = 0.75

/** In a second, for the eye only: how fast their legs went isn't known. */
private const val STRIDES = 1.42
