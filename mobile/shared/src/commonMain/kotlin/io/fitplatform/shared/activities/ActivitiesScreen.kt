package io.fitplatform.shared.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
import io.fitplatform.designsystem.PagePart
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.SkyWeather
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activities_empty_text
import io.fitplatform.shared.resources.activities_empty_title
import io.fitplatform.shared.resources.activities_filter_all
import io.fitplatform.shared.resources.activities_last_week
import io.fitplatform.shared.resources.activities_this_week
import io.fitplatform.shared.resources.activities_week_ran
import io.fitplatform.shared.resources.tab_activities
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlin.math.sin
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * The list of activities, week by week, the latest with its map. [chosen] is set beside a detail pane (see
 * [ActivitiesPanes]): the activity that pane shows, if any, is marked.
 */
@Composable
fun ActivitiesScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, chosen: Chosen? = null) {
    val vm = koinViewModel<ActivitiesViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Pull new activities whenever the tab comes back to the foreground.
    LifecycleResumeEffect(Unit) {
        vm.sync()
        onPauseOrDispose { }
    }

    val zone = remember(s.timezone) {
        s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    }
    val today = ServerClock.now().toLocalDateTime(zone).date
    // By the week each started in, where it happened: that week's Monday.
    // While older ones are still to come the last week may lack some, and its total with them, so it waits for those.
    val weeks = remember(s.activities, s.more, zone) {
        val all = s.activities.groupBy { a -> TrainingFormat.monday(ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date) }.toList()
        if (s.more && all.size > 1) all.dropLast(1) else all
    }

    FitPage(
        modifier = modifier,
        refreshing = s.syncing && s.activities.isNotEmpty(),
        onRefresh = vm::sync,
        bar = {
            PageTitle(stringResource(Res.string.tab_activities))
        },
        sky = true,
        top = {
            SkyTop(room = if (s.sports.size > 1) 92.dp else 104.dp) {
                // As wide as the page, past the words' margins, so the last sport slides out at the edge.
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
                )
            }
            else -> weeks.forEachIndexed { i, (monday, list) ->
                part(key = "week-$monday", top = if (i == 0) 0.dp else 24.dp, like = "week") {
                    // A few weeks before the end, so the older ones are there by the time it is reached.
                    if (s.more && i >= weeks.size - 3) LaunchedEffect(s.activities.size) { vm.more() }
                    WeekTitle(monday, today, list, s.units)
                }
                items(list, key = { it.id }, contentType = { "row" }) { a ->
                    PagePart { ActivityRow(a, s.units, ActivityFormat.startWords(a.startAt, a.utcOffsetS, zone, today), chosen) { onOpen(a.id) } }
                }
            }
        }
        if (s.more) part(key = "more") {
            LaunchedEffect(s.activities.size) { vm.more() }
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = FitColors.Muted, strokeWidth = 2.dp) }
        }
    }
}

@Composable
private fun Filters(sports: List<Sport>, filter: Sport?, onFilter: (Sport?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 16.dp)) {
        item { FitChip(stringResource(Res.string.activities_filter_all), filter == null, { onFilter(null) }) }
        items(sports, key = { it.name }) { sport ->
            FitChip(ActivityFormat.sportsLabel(sport).resolve(), filter == sport, { onFilter(if (filter == sport) null else sport) })
        }
    }
}

/** The week, and what was run in it. */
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
}

/** One activity in a list: the sky it was done under, what it was and when, how far and how fast. */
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
            Text(a.name.ifBlank { ActivityFormat.sportLabel(a.sport).resolve() }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(over.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            ActivityFormat.size(a, units)?.let { Text(it.resolve(), style = MaterialTheme.typography.titleLarge, maxLines = 1) }
            ActivityFormat.paceOrSpeedWords(a.sport, a.avgSpeedMps, units)?.takeIf { (a.distanceM ?: 0.0) > 0 }?.let {
                Text(it.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1)
            }
        }
    }
}

private fun Modifier.marked(chosen: Boolean?) = if (chosen == null) this else semantics { selected = chosen }

private val TileHills = SkyHills.plain(0.36f).copy(
    near = { x, _ -> 7 + 3 * sin(x / 20) }, pines = false, horizon = 26.dp, sunHeight = 28.dp, sunRadius = 8.dp, margin = 18.dp,
)

/** The sky an activity started under, at its own hour and over where it was; still, however many are in a list. */
@Composable
internal fun ActivityTile(a: ActivitySummary, modifier: Modifier = Modifier) {
    val sky = koinInject<SkyModel>()
    val time = remember(a.id, a.startAt) { sky.timeOf(a) }
    SkyScene(TileHills, modifier.size(70.dp).clip(MaterialTheme.shapes.medium), time, SkyWeather.CLEAR, living = false)
}

@Composable
internal fun rememberRoute(polyline: String?): RouteGeometry? = remember(polyline) { polyline?.let { RouteGeometry.of(decodePolyline(it)) } }

internal fun sportIcon(sport: Sport) = when (sport) {
    Sport.STRENGTH -> FitIcons.Dumbbell
    Sport.CYCLING -> FitIcons.Bike
    Sport.SWIMMING -> FitIcons.Wave
    else -> FitIcons.Activity
}
