package io.fitplatform.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.displayName
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitPullToRefreshBox
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.activity_back_to_list
import io.fitplatform.shared.resources.activity_deleted_title
import io.fitplatform.shared.resources.activity_not_loaded
import io.fitplatform.shared.resources.activity_unavailable_title
import io.fitplatform.shared.resources.activity_untitled
import io.fitplatform.shared.resources.column_distance
import io.fitplatform.shared.resources.column_elevation
import io.fitplatform.shared.resources.column_hr
import io.fitplatform.shared.resources.column_km
import io.fitplatform.shared.resources.column_lap
import io.fitplatform.shared.resources.column_mile
import io.fitplatform.shared.resources.column_pace
import io.fitplatform.shared.resources.column_speed
import io.fitplatform.shared.resources.column_time
import io.fitplatform.shared.resources.efforts_text
import io.fitplatform.shared.resources.efforts_title
import io.fitplatform.shared.resources.laps_text
import io.fitplatform.shared.resources.laps_title
import io.fitplatform.shared.resources.map_finish
import io.fitplatform.shared.resources.map_open_full_screen
import io.fitplatform.shared.resources.map_shape_only
import io.fitplatform.shared.resources.map_start
import io.fitplatform.shared.resources.sources_calculated
import io.fitplatform.shared.resources.sources_device
import io.fitplatform.shared.resources.sources_software
import io.fitplatform.shared.resources.sources_watch
import io.fitplatform.shared.resources.splits_text_km
import io.fitplatform.shared.resources.splits_text_mile
import io.fitplatform.shared.resources.splits_title
import io.fitplatform.shared.resources.stat_avg_cadence
import io.fitplatform.shared.resources.stat_avg_hr
import io.fitplatform.shared.resources.stat_avg_pace
import io.fitplatform.shared.resources.stat_avg_power
import io.fitplatform.shared.resources.stat_avg_speed
import io.fitplatform.shared.resources.stat_calculated
import io.fitplatform.shared.resources.stat_calories
import io.fitplatform.shared.resources.stat_distance
import io.fitplatform.shared.resources.stat_elapsed_time
import io.fitplatform.shared.resources.stat_elevation_gain
import io.fitplatform.shared.resources.stat_elevation_loss
import io.fitplatform.shared.resources.stat_fastest_pace
import io.fitplatform.shared.resources.stat_from_watch
import io.fitplatform.shared.resources.stat_max_hr
import io.fitplatform.shared.resources.stat_max_power
import io.fitplatform.shared.resources.stat_max_speed
import io.fitplatform.shared.resources.stat_moving_time
import io.fitplatform.shared.resources.stat_training_load
import io.fitplatform.shared.resources.value_kcal
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.maplibre.compose.overlay.AttributionLinks


@Composable
fun ActivityDetailScreen(id: String, onBack: () -> Unit) {
    // Keyed by the activity: beside the list (ActivitiesPanes) one screen shows one activity after another.
    val vm = koinViewModel<ActivityDetailViewModel>(key = "activity-$id") { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    // One cursor for every chart and the route, so they all read the same moment.
    var cursorState by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    val charts = s.charts
    val cursor = cursorState?.takeIf { charts != null && it < charts.size }

    val zone = remember(s.timezone) {
        s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    }
    val summary = s.summary
    // The recorded GPS track once the detail is here, else the list entry's simplified line.
    val routeFromStreams = charts?.route?.takeIf { it.isNotEmpty() }
    val routePoints = remember(routeFromStreams, summary?.polyline) {
        routeFromStreams ?: summary?.polyline?.let(::decodePolyline)
    }
    val routeGeometry = remember(routePoints) { routePoints?.let(RouteGeometry::of) }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
            // Pinned above the list, so Back is always reachable (iPhones have no system back button).
            Header(summary, zone, onBack)
            FitPullToRefreshBox(isRefreshing = s.refreshing && !s.loading, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    s.message?.takeUnless { s.deleted }?.let { text ->
                        item(key = "message") {
                            Column {
                                MessageBanner(text.resolve(), isError = s.messageIsError)
                                TextButton(onClick = vm::dismissMessage, modifier = Modifier.align(Alignment.End)) {
                                    Text(stringResource(Res.string.action_dismiss))
                                }
                            }
                        }
                    }
                    when {
                        s.deleted -> item(key = "deleted") {
                            EmptyState(
                                icon = FitIcons.Activity,
                                title = stringResource(Res.string.activity_deleted_title),
                                message = ActivityDetailViewModel.DELETED.resolve(),
                                action = { FitPrimaryButton(text = stringResource(Res.string.activity_back_to_list), onClick = onBack) },
                            )
                        }
                        summary == null && (s.loading || s.refreshing) -> item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                        summary == null -> item(key = "unavailable") {
                            EmptyState(
                                icon = FitIcons.Activity,
                                title = stringResource(Res.string.activity_unavailable_title),
                                message = (s.message ?: uiText(Res.string.activity_not_loaded)).resolve(),
                                action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
                            )
                        }
                        else -> {
                            val detail = s.detail
                            item(key = "stats") { StatsCard(summary, detail, s.units) }
                            if (routePoints != null && routeGeometry != null) {
                                item(key = "route") { RouteCard(routeGeometry, routePoints, if (routeFromStreams != null) cursor else null) }
                            }
                            if (charts != null && charts.series.isNotEmpty()) {
                                item(key = "charts") { ChartsCard(charts, summary, detail, s.units, cursor) { cursorState = it } }
                            }
                            if (detail != null) {
                                val imperial = s.units == UnitSystem.IMPERIAL
                                val splits = if (imperial) detail.splitsMile else detail.splitsKm
                                if (splits.isNotEmpty()) {
                                    item(key = "splits") {
                                        SplitsCard(splits, if (imperial) Units.METERS_PER_MILE else Units.METERS_PER_KM, summary.sport, s.units)
                                    }
                                }
                                if (detail.laps.size > 1) item(key = "laps") { LapsCard(detail.laps, summary.sport, s.units) }
                                if (detail.bestEfforts.isNotEmpty()) item(key = "efforts") { BestEffortsCard(detail) }
                            }
                            item(key = "sources") { SourcesNote(detail) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(summary: ActivitySummary?, zone: TimeZone, onBack: () -> Unit) {
    Row(Modifier.padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.BACK)) { Icon(FitIcons.Back, contentDescription = stringResource(Res.string.action_back)) }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                summary?.name ?: stringResource(Res.string.activity_untitled),
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary != null) {
                val today = Clock.System.now().toLocalDateTime(zone).date
                Text(
                    // Under the title, the device: Garmin asks that its data name its device ("Garmin FR965").
                    listOfNotNull(
                        ActivityFormat.sportLabel(summary.sport),
                        ActivityFormat.startLabel(summary.startAt, summary.utcOffsetS, zone, today),
                        summary.device?.let { UiText.Plain(it.displayName()) },
                    ).joinedBy().resolve(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private class Stat(val value: UiText, val label: StringResource, val note: StringResource? = null)

private fun stats(s: ActivitySummary, d: ActivityDetail?, units: UnitSystem): List<Stat> = buildList {
    val pace = ActivityFormat.usesPace(s.sport)
    ActivityFormat.distance(s.distanceM, units)?.let { add(Stat(it, Res.string.stat_distance)) }
    ActivityFormat.duration(s.movingS)?.let { add(Stat(UiText.Plain(it), Res.string.stat_moving_time, Res.string.stat_calculated)) }
    ActivityFormat.duration(s.elapsedS)?.let { add(Stat(UiText.Plain(it), Res.string.stat_elapsed_time)) }
    ActivityFormat.paceOrSpeed(s.sport, s.avgSpeedMps, units)?.let { add(Stat(it, if (pace) Res.string.stat_avg_pace else Res.string.stat_avg_speed)) }
    ActivityFormat.paceOrSpeed(s.sport, d?.maxSpeedMps, units)?.let { add(Stat(it, if (pace) Res.string.stat_fastest_pace else Res.string.stat_max_speed)) }
    ActivityFormat.elevation(s.totalAscentM, units)?.let { add(Stat(it, Res.string.stat_elevation_gain)) }
    ActivityFormat.elevation(d?.totalDescentM, units)?.let { add(Stat(it, Res.string.stat_elevation_loss)) }
    s.avgHr?.let { add(Stat(ActivityFormat.bpm(it), Res.string.stat_avg_hr)) }
    d?.maxHr?.let { add(Stat(ActivityFormat.bpm(it), Res.string.stat_max_hr)) }
    Charts.format(ChartMetric.CADENCE, d?.avgCadence, units, d?.cadenceUnit)?.let { add(Stat(it, Res.string.stat_avg_cadence)) }
    d?.avgPower?.let { add(Stat(ActivityFormat.watts(it), Res.string.stat_avg_power)) }
    d?.maxPower?.let { add(Stat(ActivityFormat.watts(it), Res.string.stat_max_power)) }
    d?.calories?.let { add(Stat(uiText(Res.string.value_kcal, "$it"), Res.string.stat_calories)) }
    s.trainingLoad?.let { add(Stat(UiText.Plain(it.value.roundToLong().toString()), Res.string.stat_training_load, sourceNote(it.source))) }
    d?.deviceTrainingLoad?.let { add(Stat(UiText.Plain(it.value.roundToLong().toString()), Res.string.stat_training_load, sourceNote(it.source))) }
}

private fun sourceNote(source: MetricSource) =
    if (source == MetricSource.CALCULATED) Res.string.stat_calculated else Res.string.stat_from_watch

@Composable
private fun StatsCard(summary: ActivitySummary, detail: ActivityDetail?, units: UnitSystem) {
    val items = stats(summary, detail, units)
    if (items.isEmpty()) return
    FitCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { stat ->
                        Column(Modifier.weight(1f)) {
                            Text(stat.value.resolve(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(stat.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            stat.note?.let {
                                Text(stringResource(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RouteCard(route: RouteGeometry, points: List<Pair<Double, Double>?>, cursor: Int?) {
    var mapStatus by remember { mutableStateOf(MapStatus.LOADING) }
    var mapUnavailable by remember { mutableStateOf(false) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var credits by remember { mutableStateOf(emptyList<String>()) }
    FitCard(Modifier.testTag(TestTags.ROUTE_MAP)) {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.medium)) {
            RouteView(
                route = route,
                points = points,
                cursor = cursor,
                interactive = false,
                modifier = Modifier.fillMaxSize(),
                onTap = { fullScreen = true },
                onAttributions = { credits = it },
                onStatus = { status, unavailable ->
                    mapStatus = status
                    mapUnavailable = unavailable
                },
            )
            if (mapStatus == MapStatus.READY) {
                FilledTonalIconButton(
                    onClick = { fullScreen = true },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).testTag(TestTags.MAP_EXPAND),
                ) { Icon(FitIcons.Expand, contentDescription = stringResource(Res.string.map_open_full_screen)) }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(MaterialTheme.colorScheme.primary)
            Text(" " + stringResource(Res.string.map_start), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Dot(MaterialTheme.colorScheme.onSurface)
            Text(" " + stringResource(Res.string.map_finish), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (mapUnavailable) {
                Spacer(Modifier.weight(1f))
                Text(stringResource(Res.string.map_shape_only), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (mapStatus == MapStatus.READY && credits.isNotEmpty()) {
            AttributionLinks(
                credits,
                Modifier.padding(top = 6.dp),
                textStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            )
        }
    }
    if (fullScreen) FullScreenRouteMap(route, points, cursor, onClose = { fullScreen = false })
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(10.dp).background(color, CircleShape))

@Composable
private fun CardTitle(title: StringResource, subtitle: StringResource) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Cell(text: String, width: Dp?, modifier: Modifier = Modifier, header: Boolean = false, align: TextAlign = TextAlign.Start) {
    Text(
        text,
        style = if (header) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
        color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        textAlign = align,
        maxLines = 1,
        modifier = if (width != null) modifier.width(width) else modifier,
    )
}

@Composable
private fun SplitsCard(splits: List<SplitDto>, splitLengthM: Double, sport: Sport, units: UnitSystem) {
    val pace = ActivityFormat.usesPace(sport)
    val imperial = units == UnitSystem.IMPERIAL
    val fastest = splits.mapNotNull { it.avgSpeedMps }.maxOrNull()
    val bar = MaterialTheme.colorScheme.primary
    FitCard(Modifier.testTag(TestTags.SPLITS)) {
        CardTitle(Res.string.splits_title, if (imperial) Res.string.splits_text_mile else Res.string.splits_text_km)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cell(stringResource(if (imperial) Res.string.column_mile else Res.string.column_km), 44.dp, header = true)
            Cell(stringResource(if (pace) Res.string.column_pace else Res.string.column_speed), 84.dp, header = true)
            Spacer(Modifier.weight(1f))
            Cell(stringResource(Res.string.column_elevation), 60.dp, header = true, align = TextAlign.End)
            Cell(stringResource(Res.string.column_hr), 48.dp, header = true, align = TextAlign.End)
        }
        splits.forEach { split ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Cell(ActivityFormat.splitLabel(split.index, split.distanceM, splitLengthM).resolve(), 44.dp)
                Cell(ActivityFormat.paceOrSpeed(sport, split.avgSpeedMps, units)?.resolve() ?: "–", 84.dp)
                // Thin bar: longer is faster, relative to this activity's fastest split.
                Box(Modifier.weight(1f).padding(end = 8.dp)) {
                    val fraction = if (fastest != null && split.avgSpeedMps != null) (split.avgSpeedMps!! / fastest).toFloat() else 0f
                    if (fraction > 0f) {
                        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.05f, 1f)).height(6.dp).background(bar, RoundedCornerShape(3.dp)))
                    }
                }
                Cell(ActivityFormat.elevationDiff(split.elevationDiffM, units)?.resolve() ?: "–", 60.dp, align = TextAlign.End)
                Cell(split.avgHr?.toString() ?: "–", 48.dp, align = TextAlign.End)
            }
        }
    }
}

@Composable
private fun LapsCard(laps: List<LapDto>, sport: Sport, units: UnitSystem) {
    val pace = ActivityFormat.usesPace(sport)
    FitCard {
        CardTitle(Res.string.laps_title, Res.string.laps_text)
        Row {
            Cell(stringResource(Res.string.column_lap), 40.dp, header = true)
            Cell(stringResource(Res.string.column_distance), null, Modifier.weight(1f), header = true)
            Cell(stringResource(Res.string.column_time), 64.dp, header = true, align = TextAlign.End)
            Cell(stringResource(if (pace) Res.string.column_pace else Res.string.column_speed), 84.dp, header = true, align = TextAlign.End)
            Cell(stringResource(Res.string.column_hr), 44.dp, header = true, align = TextAlign.End)
        }
        laps.forEach { lap ->
            Row(Modifier.padding(top = 10.dp)) {
                Cell("${lap.index + 1}", 40.dp)
                Cell(ActivityFormat.distance(lap.distanceM, units)?.resolve() ?: "–", null, Modifier.weight(1f))
                Cell(ActivityFormat.duration(lap.timerS ?: lap.elapsedS) ?: "–", 64.dp, align = TextAlign.End)
                Cell(ActivityFormat.paceOrSpeed(sport, lap.avgSpeedMps, units)?.resolve() ?: "–", 84.dp, align = TextAlign.End)
                Cell(lap.avgHr?.toString() ?: "–", 44.dp, align = TextAlign.End)
            }
        }
    }
}

@Composable
private fun BestEffortsCard(detail: ActivityDetail) {
    FitCard {
        CardTitle(Res.string.efforts_title, Res.string.efforts_text)
        detail.bestEfforts.forEach { effort ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cell(ActivityFormat.effortLabel(effort.type).resolve(), null, Modifier.weight(1f))
                ActivityFormat.recordLabel(effort.prRank)?.let { label ->
                    Text(
                        label.resolve(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Cell(ActivityFormat.duration(effort.elapsedS) ?: "–", 72.dp, align = TextAlign.End)
            }
        }
    }
}

/** Says where the numbers come from, so a calculated estimate is never mistaken for a measurement. */
@Composable
private fun SourcesNote(detail: ActivityDetail?) {
    val device = detail?.device?.let { ActivityFormat.deviceName(it.manufacturer, it.product) }
    val software = detail?.device?.softwareVersion
    val text = listOfNotNull(
        if (device != null) stringResource(Res.string.sources_device, device) else stringResource(Res.string.sources_watch),
        stringResource(Res.string.sources_calculated),
        software?.let { stringResource(Res.string.sources_software, it) },
    ).joinToString(" ")
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}
