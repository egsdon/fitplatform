package io.fitplatform.shared.streets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.streets.AreaDto
import io.fitplatform.contracts.api.streets.AreaStreetDto
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TopPill
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.part
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.Dot
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.MapCredit
import io.fitplatform.shared.activities.MapStyle
import io.fitplatform.shared.activities.lines
import io.fitplatform.shared.calendar.ConfirmDialog
import io.fitplatform.shared.record.rememberLocationAccess
import io.fitplatform.shared.reminders.StreetNoteRow
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.area_defend
import io.fitplatform.shared.resources.area_more
import io.fitplatform.shared.resources.area_nobody
import io.fitplatform.shared.resources.area_none
import io.fitplatform.shared.resources.area_share
import io.fitplatform.shared.resources.area_take
import io.fitplatform.shared.resources.area_theirs
import io.fitplatform.shared.resources.area_threat
import io.fitplatform.shared.resources.area_yours
import io.fitplatform.shared.resources.map_close
import io.fitplatform.shared.resources.move_claim
import io.fitplatform.shared.resources.move_defend
import io.fitplatform.shared.resources.move_take
import io.fitplatform.shared.resources.record_run
import io.fitplatform.shared.resources.streets_days_left
import io.fitplatform.shared.resources.streets_last_day
import io.fitplatform.shared.resources.streets_line
import io.fitplatform.shared.resources.streets_looking_text
import io.fitplatform.shared.resources.streets_looking_title
import io.fitplatform.shared.resources.streets_none_text
import io.fitplatform.shared.resources.streets_none_title
import io.fitplatform.shared.resources.streets_others_none
import io.fitplatform.shared.resources.streets_play
import io.fitplatform.shared.resources.streets_play_ok
import io.fitplatform.shared.resources.streets_play_text
import io.fitplatform.shared.resources.streets_stop
import io.fitplatform.shared.resources.streets_take_runs
import io.fitplatform.shared.resources.streets_title
import io.fitplatform.shared.resources.territory_areas
import io.fitplatform.shared.resources.territory_count
import io.fitplatform.shared.resources.territory_map
import io.fitplatform.shared.resources.territory_next
import io.fitplatform.shared.resources.territory_offline
import io.fitplatform.shared.resources.territory_ranking
import io.fitplatform.shared.resources.territory_rule
import io.fitplatform.shared.resources.territory_title
import io.fitplatform.shared.resources.territory_you
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.Anchor
import org.maplibre.compose.layers.FillLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.CameraConstraints
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.StyleLoadState
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.style.TransitionOptions
import org.maplibre.compose.util.DpPadding
import org.maplibre.compose.util.MaplibreComposable
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.MultiLineString
import org.maplibre.spatialk.geojson.MultiPolygon
import org.maplibre.spatialk.geojson.Position

/** The town as a board: whose each part of it is, on a map to move around, and what to do about it. */
@Composable
fun TerritoryScreen(onBack: () -> Unit, onWay: (String) -> Unit, onRecord: () -> Unit, onOpenStreet: (String) -> Unit, /** All of your streets, and what each run added. */ onOpenTown: () -> Unit, area: String? = null) {
    val vm = koinViewModel<TerritoryViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    // Only where it may already: this page asks for nothing.
    val access = rememberLocationAccess { }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (access.allowed()) vm.locate()
        if (!opened) area?.let(vm::pick)
        opened = true
    }
    val town = s.town
    val bounds = s.bounds
    if (town?.status != StreetsStatus.READY || bounds == null) {
        FitPage(sky = true, top = { SkyTop { SkyTitle(stringResource(Res.string.territory_title)) } }, bar = { BackButton(onBack) }) {
            when {
                town == null && s.error == null -> loadingPart()
                town?.status == StreetsStatus.LOOKING -> part(key = "looking") {
                    EmptyState(icon = FitIcons.Activity, title = stringResource(Res.string.streets_looking_title), message = stringResource(Res.string.streets_looking_text))
                }
                town?.status == StreetsStatus.NO_RUNS -> part(key = "none") {
                    EmptyState(
                        icon = FitIcons.Activity, title = stringResource(Res.string.streets_none_title), message = stringResource(Res.string.streets_none_text),
                        action = { FitPrimaryButton(stringResource(Res.string.record_run), onRecord) },
                    )
                }
                town != null -> loadingPart()
                else -> part(key = "failed") { SmallNote(s.error.orEmpty()) }
            }
        }
        return
    }
    var asking by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(MapColors.Block)) {
        val panel = maxHeight * 0.46f
        // The camera keeps clear of the panel.
        Board(s, bounds, DpPadding(24.dp, 110.dp, 24.dp, panel + 24.dp), vm::tap)
        Row(Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BackButton(onBack)
            TopPill(town.town ?: stringResource(Res.string.territory_title))
        }
        Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp).fillMaxWidth()) {
            MapCredit(Modifier.padding(start = 18.dp, bottom = 6.dp), link = true)
            // Another area starts at its top again.
            key(s.picked) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = panel).background(FitColors.Ground, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 34.dp),
                ) {
                    val area = s.area?.area
                    if (area != null) Area(area, s, vm::unpick, onOpenStreet) { onWay(area.id) }
                    else Standing(s, vm::pick, onOpenTown, onPlay = { asking = true }, onStop = { vm.share(false) })
                }
            }
        }
    }
    if (asking) ConfirmDialog(
        stringResource(Res.string.streets_play), stringResource(Res.string.streets_play_text), stringResource(Res.string.streets_play_ok),
        onConfirm = { vm.share(true) }, onDismiss = { asking = false },
    )
}

/** What the area's streets are called by: the longest of them. */
@Composable
internal fun areaName(a: AreaDto): String = a.name ?: stringResource(Res.string.area_none)

/** Yours is orange. The first few others keep a colour each, told apart by eye and by name; the rest share one. */
internal fun colorOf(slot: Int?): Color = if (slot == null || slot == TerritoryState.YOU) FitColors.Accent else TownColors.Others.getOrElse(slot) { FitColors.Muted }

/** How it stands: how many areas are yours, and who holds the most. */
@Composable
private fun ColumnScope.Standing(s: TerritoryState, onPick: (String) -> Unit, onOpenTown: () -> Unit, onPlay: () -> Unit, onStop: () -> Unit) {
    val t = s.territory ?: return
    val yours = t.areas.count { it.yours }
    Text(pluralStringResource(Res.plurals.territory_areas, yours, yours), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
    ShareBar(s.holders.filter { it.areas > 0 }.map { colorOf(it.slot) to it.areas }, t.areas.size, Modifier.padding(top = 14.dp))
    SmallNote(stringResource(Res.string.territory_rule), Modifier.padding(top = 10.dp))
    val moves = remember(s.shapes, s.place) { s.moves() }
    if (moves.isNotEmpty()) {
        SectionTitle(stringResource(Res.string.territory_next), Modifier.padding(top = 20.dp))
        RowsCard(moves.map { m -> @Composable { FitRow(areaName(m.area), remark = moveWords(m, s), titleColor = if (m.kind == MoveKind.DEFEND) FitColors.Accent else FitColors.White, onClick = { onPick(m.area.id) }) } }, Modifier.testTag(TestTags.TERRITORY_NEXT))
    }
    RowsCard(listOf { FitRow(stringResource(Res.string.streets_title), Modifier.testTag(TestTags.OPEN_STREETS), remark = s.town?.let { stringResource(Res.string.streets_line, it.streetsRan, it.streets, ActivityFormat.distanceNumber(it.ranM.toDouble(), s.units).resolve(), ActivityFormat.distanceShort(it.totalM.toDouble(), s.units).resolve()) }, onClick = onOpenTown) }, Modifier.padding(top = 14.dp))
    if (t.sharing) {
        SectionTitle(stringResource(Res.string.territory_ranking), Modifier.padding(top = 20.dp))
        RowsCard(
            s.holders.mapIndexed { i, h ->
                @Composable {
                    DotRow(colorOf(h.slot)) {
                        FitRow(
                            "${i + 1}. ${h.name ?: stringResource(Res.string.territory_you)}", Modifier.weight(1f), titleColor = if (h.slot == null) FitColors.Accent else FitColors.White,
                            remark = ActivityFormat.distanceShort(h.heldM.toDouble(), s.units).resolve(), value = pluralStringResource(Res.plurals.territory_count, h.areas, h.areas),
                        )
                    }
                }
            },
            Modifier.testTag(TestTags.STREETS_OTHERS),
        )
        if (t.others.isEmpty()) SmallNote(stringResource(Res.string.streets_others_none), Modifier.padding(top = 10.dp))
        StreetNoteRow(Modifier.padding(top = 10.dp))
        FitSecondaryButton(stringResource(Res.string.streets_stop), onStop, Modifier.fillMaxWidth().padding(top = 14.dp).testTag(TestTags.STREETS_PLAY), loading = s.sharing)
    } else {
        FitPrimaryButton(stringResource(Res.string.streets_play), onPlay, Modifier.fillMaxWidth().padding(top = 18.dp).testTag(TestTags.STREETS_PLAY), loading = s.sharing)
    }
    s.sharingError?.let { SmallNote(it, Modifier.padding(top = 10.dp)) }
}

/** One area: whose it is, whose its streets are, and the way to it. */
@Composable
private fun ColumnScope.Area(a: AreaDto, s: TerritoryState, onClose: () -> Unit, onOpenStreet: (String) -> Unit, onWay: () -> Unit) {
    val others = s.territory?.others.orEmpty()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).testTag(TestTags.TERRITORY_AREA)) {
            Text(areaName(a), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(
                if (a.yours) stringResource(Res.string.area_yours) else a.owner?.let(others::getOrNull)?.let { stringResource(Res.string.area_theirs, it.name) } ?: stringResource(Res.string.area_nobody),
                style = MaterialTheme.typography.titleMedium, color = s.slotOf(a)?.let(::colorOf) ?: FitColors.Muted,
            )
        }
        RoundButton(FitIcons.Close, stringResource(Res.string.map_close), onClose)
    }
    ShareBar(listOfNotNull(FitColors.Accent to a.yoursM, a.owner?.let(others::getOrNull)?.let { colorOf(it.slot) to a.heldM }), a.totalM, Modifier.padding(top = 14.dp))
    SmallNote(
        stringResource(Res.string.area_share, ActivityFormat.distanceShort(a.yoursM.toDouble(), s.units).resolve(), ActivityFormat.distanceShort(a.totalM.toDouble(), s.units).resolve()),
        Modifier.padding(top = 8.dp),
    )
    if (!a.yours) Text(moveWords(s.move(a), s), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
    if (a.atRisk || a.yoursM < a.totalM) FitPrimaryButton(
        stringResource(if (!a.yours) Res.string.area_take else if (a.atRisk) Res.string.area_defend else Res.string.area_more), onWay,
        Modifier.fillMaxWidth().padding(top = 16.dp).testTag(TestTags.TERRITORY_WAY),
    )
    if (a.streets.isNotEmpty()) RowsCard(
        a.streets.map { x -> @Composable { DotRow(if (x.yours) FitColors.Accent else x.owner?.let(others::getOrNull)?.let { colorOf(it.slot) } ?: FitColors.Ring) { StreetRow(x) { onOpenStreet(x.name) } } } },
        Modifier.padding(top = 16.dp),
    )
}

@Composable
private fun moveWords(m: Move, s: TerritoryState): String {
    val far = ActivityFormat.distanceShort(m.meters.toDouble(), s.units).resolve()
    return when (m.kind) {
        MoveKind.DEFEND -> stringResource(Res.string.move_defend)
        MoveKind.TAKE -> stringResource(Res.string.move_take, m.area.owner?.let { s.territory?.others?.getOrNull(it)?.name }.orEmpty(), far)
        MoveKind.CLAIM -> stringResource(Res.string.move_claim, far)
    }
}

/** Who has how much of [whole], in their colours; what is left is nobody's. */
@Composable
private fun ShareBar(parts: List<Pair<Color, Int>>, whole: Int, modifier: Modifier = Modifier) {
    val left = whole - parts.sumOf { it.second }
    Row(modifier.fillMaxWidth().height(12.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (parts + (FitColors.Ring to left)).forEach { (color, much) -> if (much > 0) Box(Modifier.weight(much.toFloat()).fillMaxHeight().background(color)) }
    }
}

/** On the map while recording: the area one is in, and whose it is. */
@Composable
internal fun AreaPill(a: AreaDto, s: TerritoryState) {
    val owner = a.owner?.let { s.territory?.others?.getOrNull(it) }
    Column(Modifier.background(FitColors.Ground, RoundedCornerShape(24.dp)).heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 5.dp).testTag(TestTags.RECORD_AREA), verticalArrangement = Arrangement.Center) {
        Text(areaName(a), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (a.yours) stringResource(Res.string.area_yours) else owner?.let { stringResource(Res.string.area_theirs, it.name) } ?: stringResource(Res.string.area_nobody),
            style = MaterialTheme.typography.bodySmall, color = s.slotOf(a)?.let(::colorOf) ?: FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RowScope.StreetRow(x: AreaStreetDto, onClick: () -> Unit) {
    val left = x.daysLeft
    FitRow(
        x.name, Modifier.weight(1f), onClick = onClick, remark = x.threat?.let { stringResource(Res.string.area_threat, it) },
        value = when {
            !x.yours -> pluralStringResource(Res.plurals.streets_take_runs, x.days, x.days)
            left == null -> null
            left == 0 -> stringResource(Res.string.streets_last_day)
            else -> pluralStringResource(Res.plurals.streets_days_left, left, left)
        },
    )
}

@Composable
private fun DotRow(color: Color, row: @Composable RowScope.() -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(12.dp).background(color, CircleShape))
        row()
    }

private fun List<AreaShape>.filled() = GeoJsonData.Features(MultiPolygon(map { a -> listOf(a.edge.map { (lat, lng) -> Position(longitude = lng, latitude = lat) }) }))

private fun List<AreaShape>.edges() = GeoJsonData.Features(MultiLineString(map { a -> a.edge.map { (lat, lng) -> Position(longitude = lng, latitude = lat) } }))

/** The areas in their holders' colours, and the streets that make them so. Yours that are at risk come and go. [quiet]: under a run being recorded, only the areas, and still. */
@Composable
@MaplibreComposable
internal fun AreaLayers(s: TerritoryState, quiet: Boolean = false) {
    val colored = remember(s.shapes, quiet) { s.shapes.filter { s.slotOf(it.area) != null && (quiet || !it.area.atRisk) }.groupBy { colorOf(s.slotOf(it.area)) }.mapValues { it.value.filled() } }
    val risky = remember(s.shapes, quiet) { s.shapes.filter { it.area.atRisk && !quiet }.takeIf { it.isNotEmpty() }?.filled() }
    val edges = remember(s.shapes) { s.shapes.edges() }
    val lines = remember(s.holders, quiet) { s.holders.takeIf { !quiet }.orEmpty().mapNotNull { h -> h.lines?.let { colorOf(h.slot) to it } }.groupBy({ it.first }, { it.second }).mapValues { it.value.lines() } }
    var low by remember { mutableStateOf(false) }
    LaunchedEffect(risky != null) {
        // The map fades from one to the other by itself, so the page isn't drawn again in between.
        while (risky != null) {
            delay(PULSE_MS)
            low = !low
        }
    }
    colored.forEach { (color, areas) -> key(color) { FillLayer(id = "areas-${color.value}", source = rememberGeoJsonSource(areas), color = const(color), opacity = const(if (quiet) FILL_QUIET else FILL)) } }
    if (risky != null) FillLayer(
        id = "areas-risk", source = rememberGeoJsonSource(risky), color = const(FitColors.Accent), opacity = const(if (low) FILL_LOW else FILL_HIGH), opacityTransition = TransitionOptions(PULSE_MS.milliseconds),
    )
    LineLayer(id = "area-edges", source = rememberGeoJsonSource(edges), color = const(FitColors.White), opacity = const(0.16f), width = const(1.dp))
    lines.forEach { (color, held) ->
        key(color) { LineLayer(id = "held-${color.value}", source = rememberGeoJsonSource(held), color = const(color), width = const(3.dp), cap = const(LineCap.Round), join = const(LineJoin.Round)) }
    }
}

/** The town with its areas, to move around in and to tap. */
@Composable
private fun Board(s: TerritoryState, bounds: MapBounds, clear: DpPadding, onTap: (Double, Double) -> Unit) {
    val picked = remember(s.area) { listOfNotNull(s.area).edges() }
    val state = rememberMapState(
        baseStyle = remember { BaseStyle.Json(MapStyle.NAMED) },
        initialCameraPosition = remember { CameraPosition(center = Position(longitude = (bounds.west + bounds.east) / 2, latitude = (bounds.south + bounds.north) / 2), zoom = 12.0) },
    ) {
        // The names of streets and places stay readable on top.
        Anchor.Below(MapStyle.FIRST_NAMES) {
            AreaLayers(s)
            if (s.area != null) LineLayer(id = "area-picked", source = rememberGeoJsonSource(picked), color = const(FitColors.White), width = const(3.dp), join = const(LineJoin.Round))
        }
    }
    LaunchedEffect(state, bounds) { state.fitCameraToBounds(BoundingBox(west = bounds.west, south = bounds.south, east = bounds.east, north = bounds.north), CameraFit(fitPadding = clear)) }
    val description = stringResource(Res.string.territory_map)
    val failed = state.style.loadState is StyleLoadState.Failed
    Box(Modifier.fillMaxSize().testTag(TestTags.TERRITORY_MAP)) {
        MaplibreMap(
            modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
            state = state,
            cameraConstraints = remember { CameraConstraints { maxZoom = 18.0 } },
            interactions = remember(onTap) {
                MapInteractions {
                    callbacks {
                        click {
                            onEvent { e ->
                                e.position?.let { onTap(it.latitude, it.longitude) }
                                ClickResult.Consume
                            }
                        }
                    }
                }
            },
            overlay = { s.place?.let { Dot(it, 20.dp, 4.dp, edge = true) } },
        )
        if (failed) TopPill(stringResource(Res.string.territory_offline), Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 76.dp))
    }
}

private const val FILL = 0.34f
private const val FILL_QUIET = 0.2f
private const val FILL_LOW = 0.12f
private const val FILL_HIGH = 0.5f
private const val PULSE_MS = 1_100L
