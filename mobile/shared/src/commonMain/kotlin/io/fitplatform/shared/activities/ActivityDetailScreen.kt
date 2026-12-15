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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.LapDto
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.SplitDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.domain.ActivityDetail
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.maplibre.compose.overlay.AttributionLinks
import kotlin.math.roundToLong
import kotlin.time.Clock

private const val CALCULATED = "Calculated"
private const val FROM_WATCH = "From your watch"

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
            PullToRefreshBox(isRefreshing = s.refreshing && !s.loading, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    s.message?.takeUnless { s.deleted }?.let { text ->
                        item(key = "message") {
                            Column {
                                MessageBanner(text, isError = s.messageIsError)
                                TextButton(onClick = vm::dismissMessage, modifier = Modifier.align(Alignment.End)) { Text("Dismiss") }
                            }
                        }
                    }
                    when {
                        s.deleted -> item(key = "deleted") {
                            EmptyState(
                                icon = FitIcons.Activity,
                                title = "Activity deleted",
                                message = ActivityDetailViewModel.DELETED,
                                action = { FitPrimaryButton(text = "Back to activities", onClick = onBack) },
                            )
                        }
                        summary == null && (s.loading || s.refreshing) -> item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                        summary == null -> item(key = "unavailable") {
                            EmptyState(
                                icon = FitIcons.Activity,
                                title = "Not available offline",
                                message = s.message ?: "This activity couldn't be loaded.",
                                action = { FitPrimaryButton(text = "Try again", onClick = vm::refresh) },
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
        IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.BACK)) { Icon(FitIcons.Back, contentDescription = "Back") }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                summary?.name ?: "Activity",
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary != null) {
                val today = Clock.System.now().toLocalDateTime(zone).date
                Text(
                    "${ActivityFormat.sportLabel(summary.sport)} · ${ActivityFormat.startLabel(summary.startAt, summary.utcOffsetS, zone, today)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private class Stat(val value: String, val label: String, val note: String? = null)

private fun stats(s: ActivitySummary, d: ActivityDetail?, units: UnitSystem): List<Stat> = buildList {
    val pace = ActivityFormat.usesPace(s.sport)
    ActivityFormat.distance(s.distanceM, units)?.let { add(Stat(it, "Distance")) }
    ActivityFormat.duration(s.movingS)?.let { add(Stat(it, "Moving time", CALCULATED)) }
    ActivityFormat.duration(s.elapsedS)?.let { add(Stat(it, "Elapsed time")) }
    ActivityFormat.paceOrSpeed(s.sport, s.avgSpeedMps, units)?.let { add(Stat(it, if (pace) "Avg pace" else "Avg speed")) }
    ActivityFormat.paceOrSpeed(s.sport, d?.maxSpeedMps, units)?.let { add(Stat(it, if (pace) "Fastest pace" else "Max speed")) }
    ActivityFormat.elevation(s.totalAscentM, units)?.let { add(Stat(it, "Elevation gain")) }
    ActivityFormat.elevation(d?.totalDescentM, units)?.let { add(Stat(it, "Elevation loss")) }
    s.avgHr?.let { add(Stat("$it bpm", "Avg heart rate")) }
    d?.maxHr?.let { add(Stat("$it bpm", "Max heart rate")) }
    Charts.format(ChartMetric.CADENCE, d?.avgCadence, units, d?.cadenceUnit)?.let { add(Stat(it, "Avg cadence")) }
    d?.avgPower?.let { add(Stat("$it W", "Avg power")) }
    d?.maxPower?.let { add(Stat("$it W", "Max power")) }
    d?.calories?.let { add(Stat("$it kcal", "Calories")) }
    s.trainingLoad?.let { add(Stat(it.value.roundToLong().toString(), "Training load", sourceNote(it.source))) }
    d?.deviceTrainingLoad?.let { add(Stat(it.value.roundToLong().toString(), "Training load", sourceNote(it.source))) }
}

private fun sourceNote(source: MetricSource) = if (source == MetricSource.CALCULATED) CALCULATED else FROM_WATCH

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
                            Text(stat.value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stat.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            stat.note?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                ) { Icon(FitIcons.Expand, contentDescription = "Open the map full screen") }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(MaterialTheme.colorScheme.primary)
            Text(" Start", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Dot(MaterialTheme.colorScheme.onSurface)
            Text(" Finish", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (mapUnavailable) {
                Spacer(Modifier.weight(1f))
                Text("No map right now, route shape only", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun CardTitle(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val unit = if (units == UnitSystem.IMPERIAL) "mile" else "km"
    val fastest = splits.mapNotNull { it.avgSpeedMps }.maxOrNull()
    val bar = MaterialTheme.colorScheme.primary
    FitCard(Modifier.testTag(TestTags.SPLITS)) {
        CardTitle("Splits", "Each $unit, calculated from your recording. Moving time only.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cell(unit.uppercase(), 44.dp, header = true)
            Cell(if (pace) "PACE" else "SPEED", 84.dp, header = true)
            Spacer(Modifier.weight(1f))
            Cell("ELEV", 60.dp, header = true, align = TextAlign.End)
            Cell("HR", 48.dp, header = true, align = TextAlign.End)
        }
        splits.forEach { split ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Cell(ActivityFormat.splitLabel(split.index, split.distanceM, splitLengthM), 44.dp)
                Cell(ActivityFormat.paceOrSpeed(sport, split.avgSpeedMps, units) ?: "–", 84.dp)
                // Thin bar: longer is faster, relative to this activity's fastest split.
                Box(Modifier.weight(1f).padding(end = 8.dp)) {
                    val fraction = if (fastest != null && split.avgSpeedMps != null) (split.avgSpeedMps!! / fastest).toFloat() else 0f
                    if (fraction > 0f) {
                        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.05f, 1f)).height(6.dp).background(bar, RoundedCornerShape(3.dp)))
                    }
                }
                Cell(ActivityFormat.elevationDiff(split.elevationDiffM, units) ?: "–", 60.dp, align = TextAlign.End)
                Cell(split.avgHr?.toString() ?: "–", 48.dp, align = TextAlign.End)
            }
        }
    }
}

@Composable
private fun LapsCard(laps: List<LapDto>, sport: Sport, units: UnitSystem) {
    val pace = ActivityFormat.usesPace(sport)
    FitCard {
        CardTitle("Laps", "As your watch recorded them.")
        Row {
            Cell("LAP", 40.dp, header = true)
            Cell("DISTANCE", null, Modifier.weight(1f), header = true)
            Cell("TIME", 64.dp, header = true, align = TextAlign.End)
            Cell(if (pace) "PACE" else "SPEED", 84.dp, header = true, align = TextAlign.End)
            Cell("HR", 44.dp, header = true, align = TextAlign.End)
        }
        laps.forEach { lap ->
            Row(Modifier.padding(top = 10.dp)) {
                Cell("${lap.index + 1}", 40.dp)
                Cell(ActivityFormat.distance(lap.distanceM, units) ?: "–", null, Modifier.weight(1f))
                Cell(ActivityFormat.duration(lap.timerS ?: lap.elapsedS) ?: "–", 64.dp, align = TextAlign.End)
                Cell(ActivityFormat.paceOrSpeed(sport, lap.avgSpeedMps, units) ?: "–", 84.dp, align = TextAlign.End)
                Cell(lap.avgHr?.toString() ?: "–", 44.dp, align = TextAlign.End)
            }
        }
    }
}

@Composable
private fun BestEffortsCard(detail: ActivityDetail) {
    FitCard {
        CardTitle("Best efforts", "Calculated: your fastest stretch of each distance in this run.")
        detail.bestEfforts.forEach { effort ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cell(ActivityFormat.effortLabel(effort.type), null, Modifier.weight(1f))
                ActivityFormat.recordLabel(effort.prRank)?.let { label ->
                    Text(
                        label,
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
    val text = buildString {
        append(if (device != null) "Recorded by your $device" else "Recorded by your watch")
        append(" unless marked Calculated. Calculated values come from your recorded samples: moving time leaves out ")
        append("pauses and standing still, splits and best efforts use the distance and time samples, and training ")
        append("load uses your heart rate and max heart rate (Edwards' method).")
        if (detail?.device?.softwareVersion != null) append(" Watch software ${detail.device!!.softwareVersion}.")
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}
