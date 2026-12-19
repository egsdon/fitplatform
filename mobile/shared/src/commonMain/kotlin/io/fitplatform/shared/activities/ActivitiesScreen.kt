package io.fitplatform.shared.activities

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.displayName
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitPullToRefreshBox
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.activities_empty_text
import io.fitplatform.shared.resources.activities_empty_title
import io.fitplatform.shared.resources.activities_filter_all
import io.fitplatform.shared.resources.activities_import_file
import io.fitplatform.shared.resources.activities_import_icon
import io.fitplatform.shared.resources.stat_avg_hr_short
import io.fitplatform.shared.resources.stat_avg_pace
import io.fitplatform.shared.resources.stat_avg_speed
import io.fitplatform.shared.resources.stat_distance
import io.fitplatform.shared.resources.stat_moving_time
import io.fitplatform.shared.resources.stat_time
import io.fitplatform.shared.resources.tab_activities
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlin.math.cos
import kotlin.math.max
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The list of activities. [chosen] is set beside a detail pane (see [ActivitiesPanes]): the card of the activity
 * that pane shows, if any, is outlined.
 */
@Composable
fun ActivitiesScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, chosen: Chosen? = null) {
    val vm = koinViewModel<ActivitiesViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val pickFile = rememberFilePicker(onPicked = vm::import, onError = vm::showError)

    // Pull new activities whenever the tab comes back to the foreground.
    LifecycleResumeEffect(Unit) {
        vm.sync()
        onPauseOrDispose { }
    }

    val zone = remember(s.timezone) {
        s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    }
    val today = Clock.System.now().toLocalDateTime(zone).date
    // By the month each started in, where it happened: the first of that month.
    val months = remember(s.activities, zone) {
        s.activities.groupBy { a -> ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date.let { LocalDate(it.year, it.month, 1) } }.toList()
    }

    FitPullToRefreshBox(isRefreshing = s.syncing, onRefresh = vm::sync, modifier = modifier.fillMaxSize()) {
        TabPage(
            title = stringResource(Res.string.tab_activities),
            scrollable = false,
            actions = {
                if (s.importing) {
                    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = pickFile) {
                        Icon(FitIcons.Upload, contentDescription = stringResource(Res.string.activities_import_icon))
                    }
                }
            },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                s.message?.let { text ->
                    item(key = "message") {
                        Column {
                            MessageBanner(text.resolve(), isError = s.messageIsError)
                            TextButton(onClick = vm::dismissMessage, modifier = Modifier.align(Alignment.End)) {
                                Text(stringResource(Res.string.action_dismiss))
                            }
                        }
                    }
                }
                if (s.sports.size > 1) {
                    item(key = "filters") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(selected = s.filter == null, onClick = { vm.setFilter(null) }, label = { Text(stringResource(Res.string.activities_filter_all)) }) }
                            items(s.sports, key = { it.name }) { sport ->
                                FilterChip(
                                    selected = s.filter == sport,
                                    onClick = { vm.setFilter(if (s.filter == sport) null else sport) },
                                    label = { Text(ActivityFormat.sportLabel(sport).resolve()) },
                                )
                            }
                        }
                    }
                }
                when {
                    !s.loaded -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                    s.activities.isEmpty() -> item(key = "empty") {
                        EmptyState(
                            icon = FitIcons.Activity,
                            title = stringResource(Res.string.activities_empty_title),
                            message = stringResource(Res.string.activities_empty_text),
                            action = {
                                FitPrimaryButton(text = stringResource(Res.string.activities_import_file), onClick = pickFile, loading = s.importing)
                            },
                        )
                    }
                    else -> months.forEach { (month, list) ->
                        item(key = "h-$month") { SectionHeader(Dates.monthYear(month).resolve()) }
                        items(list, key = { it.id }) { a ->
                            ActivityCard(a, s.units, zone, today, selected = chosen?.let { it.id == a.id }, onClick = { onOpen(a.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityCard(
    a: ActivitySummary,
    units: UnitSystem,
    zone: TimeZone,
    today: LocalDate,
    selected: Boolean?,
    onClick: () -> Unit,
) {
    FitCard(Modifier.testTag(TestTags.ACTIVITY_CARD), onClick = onClick, selected = selected) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            a.polyline?.let { RouteThumbnail(it, Modifier.size(64.dp)) }
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    // The device beside the start: Garmin asks that its data name its device ("Garmin FR965").
                    listOfNotNull(
                        ActivityFormat.sportLabel(a.sport),
                        ActivityFormat.startLabel(a.startAt, a.utcOffsetS, zone, today),
                        a.device?.let { UiText.Plain(it.displayName()) },
                    ).joinedBy().resolve(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val stats = buildList {
            ActivityFormat.distance(a.distanceM, units)?.let { add(it to Res.string.stat_distance) }
            ActivityFormat.duration(a.movingS ?: a.elapsedS)?.let {
                add(UiText.Plain(it) to if (a.movingS != null) Res.string.stat_moving_time else Res.string.stat_time)
            }
            ActivityFormat.paceOrSpeed(a.sport, a.avgSpeedMps, units)?.let {
                add(it to if (ActivityFormat.usesPace(a.sport)) Res.string.stat_avg_pace else Res.string.stat_avg_speed)
            }
            a.avgHr?.let { add(ActivityFormat.bpm(it) to Res.string.stat_avg_hr_short) }
        }
        if (stats.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                stats.forEach { (value, label) ->
                    Column(Modifier.weight(1f)) {
                        Text(value.resolve(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The route's shape, drawn from the simplified polyline. No map tiles: those come with the detail screen. */
@Composable
private fun RouteThumbnail(polyline: String, modifier: Modifier) {
    val points = remember(polyline) { decodePolyline(polyline) }
    if (points.size < 2) return
    val color = MaterialTheme.colorScheme.primary
    Canvas(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium)
            .padding(8.dp),
    ) {
        // Equirectangular projection: good enough at the scale of one activity.
        val midLat = (points.minOf { it.first } + points.maxOf { it.first }) / 2
        val kx = cos(midLat * kotlin.math.PI / 180)
        val xs = points.map { it.second * kx }
        val ys = points.map { it.first }
        val minX = xs.min(); val minY = ys.min()
        val span = max(xs.max() - minX, ys.max() - minY).takeIf { it > 0 } ?: return@Canvas
        val scale = minOf(size.width, size.height) / span
        val offX = (size.width - (xs.max() - minX) * scale) / 2
        val offY = (size.height - (ys.max() - minY) * scale) / 2
        val path = Path()
        points.indices.forEach { i ->
            val o = Offset((offX + (xs[i] - minX) * scale).toFloat(), (size.height - offY - (ys[i] - minY) * scale).toFloat())
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
