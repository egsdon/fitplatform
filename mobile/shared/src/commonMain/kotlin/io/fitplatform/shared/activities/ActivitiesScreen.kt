package io.fitplatform.shared.activities

import androidx.compose.foundation.interaction.MutableInteractionSource
import io.fitplatform.contracts.api.activity.displayName
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.PagePart
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.sinksWhenPressed
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_empty_text
import io.fitplatform.shared.resources.activities_empty_title
import io.fitplatform.shared.resources.activities_filter_all
import io.fitplatform.shared.resources.activities_import_file
import io.fitplatform.shared.resources.activities_import_icon
import io.fitplatform.shared.resources.activities_last_week
import io.fitplatform.shared.resources.activities_this_week
import io.fitplatform.shared.resources.activities_week_ran
import io.fitplatform.shared.resources.tab_activities
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

/**
 * The list of activities, week by week, the latest with its map. [chosen] is set beside a detail pane (see
 * [ActivitiesPanes]): the activity that pane shows, if any, is marked.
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
    // By the week each started in, where it happened: that week's Monday.
    val weeks = remember(s.activities, zone) {
        s.activities.groupBy { a -> TrainingFormat.monday(ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date) }.toList()
    }
    val latest = s.activities.firstOrNull()?.takeIf { it.polyline != null }?.id

    FitPage(
        modifier = modifier,
        refreshing = s.syncing && s.activities.isNotEmpty(),
        onRefresh = vm::sync,
        bar = {
            PageTitle(stringResource(Res.string.tab_activities))
            if (s.importing) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), color = FitColors.White, strokeWidth = 2.dp)
            } else {
                RoundButton(FitIcons.Upload, stringResource(Res.string.activities_import_icon), pickFile)
            }
        },
        top = {
            Column(Modifier.fillMaxWidth().padding(top = pageTopPadding(), bottom = PanelOverlap + if (s.sports.size > 1) 18.dp else 4.dp)) {
                if (s.sports.size > 1) Filters(s.sports, s.filter, vm::setFilter)
            }
        },
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        when {
            !s.loaded -> loadingPart()
            s.activities.isEmpty() -> part(key = "empty") {
                EmptyState(
                    icon = FitIcons.Activity,
                    title = stringResource(Res.string.activities_empty_title),
                    message = stringResource(Res.string.activities_empty_text),
                    action = { FitPrimaryButton(stringResource(Res.string.activities_import_file), pickFile, loading = s.importing) },
                )
            }
            else -> weeks.forEachIndexed { i, (monday, list) ->
                part(key = "week-$monday", top = if (i == 0) 0.dp else 24.dp, like = "week") { WeekTitle(monday, today, list, s.units) }
                items(list, key = { it.id }, contentType = { if (it.id == latest) "latest" else "row" }) { a ->
                    PagePart {
                        if (a.id == latest) {
                            LatestCard(a, s.units, zone, today, chosen) { onOpen(a.id) }
                        } else {
                            ActivityRow(a, s.units, ActivityFormat.startWords(a.startAt, a.utcOffsetS, zone, today), chosen) { onOpen(a.id) }
                        }
                    }
                }
            }
        }
        if (latest == null && s.activities.any { it.polyline != null }) part(key = "map-credit", top = 16.dp) { SmallNote(MapStyle.CREDIT) }
    }
}

@Composable
private fun Filters(sports: List<Sport>, filter: Sport?, onFilter: (Sport?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
        item { FitChip(stringResource(Res.string.activities_filter_all), filter == null, { onFilter(null) }) }
        items(sports, key = { it.name }) { sport ->
            FitChip(ActivityFormat.sportsLabel(sport).resolve(), filter == sport, { onFilter(if (filter == sport) null else sport) })
        }
    }
}

/** The week, what was run in it, and the watch its activities are from: Garmin asks that its data name its device. */
@Composable
private fun WeekTitle(monday: LocalDate, today: LocalDate, list: List<ActivitySummary>, units: UnitSystem) {
    val thisMonday = TrainingFormat.monday(today)
    val title = when (monday) {
        thisMonday -> uiText(Res.string.activities_this_week)
        thisMonday.minus(DatePeriod(days = 7)) -> uiText(Res.string.activities_last_week)
        else -> Dates.range(monday, monday.plus(DatePeriod(days = 6)))
    }
    val run = ActivityFormat.distanceRound(list.filter { it.sport == Sport.RUNNING }.sumOf { it.distanceM ?: 0.0 }, units)
    SectionTitle(title.resolve(), remark = run?.let { stringResource(Res.string.activities_week_ran, it.resolve()) })
    val devices = list.mapNotNull { it.device?.displayName() }.distinct()
    if (devices.isNotEmpty()) SmallNote(devices.joinToString(), Modifier.padding(bottom = 10.dp))
}

/** The latest activity, with the map of where it was. */
@Composable
private fun LatestCard(a: ActivitySummary, units: UnitSystem, zone: TimeZone, today: LocalDate, chosen: Chosen?, onClick: () -> Unit) {
    val route = rememberRoute(a.polyline)
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = press,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).sinksWhenPressed(press).testTag(TestTags.ACTIVITY_CARD).marked(chosen?.let { it.id == a.id }),
        shape = MaterialTheme.shapes.large,
        color = FitColors.Top,
        contentColor = FitColors.White,
    ) {
        Column {
            if (route != null) RoutePicture(route, Modifier.fillMaxWidth().height(200.dp).clearAndSetSemantics { }, creditBottom = 6.dp)
            Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(ActivityFormat.startWords(a.startAt, a.utcOffsetS, zone, today).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                    ActivityFormat.size(a, units)?.let { Text(it.resolve(), style = MaterialTheme.typography.headlineLarge) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    ActivityFormat.duration(a.movingS ?: a.elapsedS)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                    ActivityFormat.paceOrSpeedWords(a.sport, a.avgSpeedMps, units)?.let {
                        Text(it.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

/** One activity in a list: where it was, or what sport, when, how far and how fast. */
@Composable
internal fun ActivityRow(a: ActivitySummary, units: UnitSystem, over: UiText, chosen: Chosen? = null, onClick: () -> Unit) {
    val marked = chosen?.let { it.id == a.id }
    Row(
        Modifier.fillMaxWidth().testTag(TestTags.ACTIVITY_CARD).marked(marked)
            .clip(MaterialTheme.shapes.medium)
            .then(if (marked == true) Modifier.background(FitColors.Raised) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ActivityTile(a)
        Column(Modifier.weight(1f)) {
            Text(over.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            ActivityFormat.size(a, units)?.let { Text(it.resolve(), style = MaterialTheme.typography.titleLarge.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize)) }
            Text(ActivityFormat.line(a, units).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        Spacer(Modifier.size(2.dp))
    }
}

private fun Modifier.marked(chosen: Boolean?) = if (chosen == null) this else semantics { selected = chosen }

private val TileSize = DpSize(76.dp, 76.dp)
private val TilePadding = PaddingValues(13.dp)

/** The route on its streets, or the sport's icon where there is no route. */
@Composable
internal fun ActivityTile(a: ActivitySummary, modifier: Modifier = Modifier) {
    val route = rememberRoute(a.polyline)
    Box(modifier.size(TileSize).clip(MaterialTheme.shapes.medium).background(FitColors.Top).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (route != null) {
            RoutePicture(route, padding = TilePadding, lineWidth = 3.dp, size = TileSize)
        } else {
            Icon(sportIcon(a.sport), null, Modifier.size(28.dp))
        }
    }
}

@Composable
internal fun rememberRoute(polyline: String?): RouteGeometry? = remember(polyline) { polyline?.let { RouteGeometry.of(decodePolyline(it)) } }

internal fun sportIcon(sport: Sport) = when (sport) {
    Sport.STRENGTH -> FitIcons.Dumbbell
    Sport.CYCLING -> FitIcons.Bike
    Sport.SWIMMING -> FitIcons.Wave
    else -> FitIcons.Activity
}
