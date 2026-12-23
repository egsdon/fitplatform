package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.PagePart
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TrailColor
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
import io.fitplatform.shared.resources.activities_filter
import io.fitplatform.shared.resources.activities_filter_all
import io.fitplatform.shared.resources.activities_last_week
import io.fitplatform.shared.resources.activities_this_week
import io.fitplatform.shared.resources.activities_week_ran
import io.fitplatform.shared.resources.detail_distance
import io.fitplatform.shared.resources.detail_time
import io.fitplatform.shared.resources.home_first_run
import io.fitplatform.shared.resources.tab_activities
import io.fitplatform.shared.trophies.Trophy
import io.fitplatform.shared.trophies.TrophyBadge
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTop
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

/**
 * The list of activities, week by week, the latest with its map. [chosen] is set beside a detail pane (see
 * [ActivitiesPanes]): the activity that pane shows, if any, is marked.
 */
@Composable
fun ActivitiesScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, chosen: Chosen? = null, onRecord: () -> Unit = {}) {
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

    var picking by rememberSaveable { mutableStateOf(false) }
    val month = remember(s.recent, s.filter, s.units, zone, today) { FeedMonth.of(s.recent, s.filter, today, zone, s.units) }

    FitPage(
        modifier = modifier,
        refreshing = s.syncing && s.activities.isNotEmpty(),
        onRefresh = vm::sync,
        bar = {
            PageTitle(s.filter?.let { ActivityFormat.sportsLabel(it).resolve() } ?: stringResource(Res.string.tab_activities))
            if (s.sports.size > 1) RoundButton(FitIcons.Filter, stringResource(Res.string.activities_filter), { picking = true }, Modifier.testTag(TestTags.ACTIVITY_FILTER), content = if (s.filter != null) FitColors.Accent else FitColors.White)
        },
        sky = true,
        top = { MonthTop(if (s.activities.isEmpty()) null else month) },
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        when {
            !s.loaded -> loadingPart()
            s.activities.isEmpty() -> part(key = "empty") {
                EmptyState(
                    icon = FitIcons.Activity,
                    title = stringResource(Res.string.activities_empty_title),
                    message = stringResource(Res.string.activities_empty_text),
                    action = { FitPrimaryButton(stringResource(Res.string.home_first_run), onRecord) },
                )
            }
            else -> weeks.forEachIndexed { i, (monday, list) ->
                part(key = "week-$monday", top = if (i == 0) 0.dp else 24.dp, like = "week") {
                    // A few weeks before the end, so the older ones are there by the time it is reached.
                    if (s.more && i >= weeks.size - 3) LaunchedEffect(s.activities.size) { vm.more() }
                    WeekTitle(monday, today, list, s.units)
                }
                items(list, key = { it.id }, contentType = { "card" }) { a ->
                    PagePart(Modifier.padding(bottom = 14.dp)) { ActivityCard(a, s.units, ActivityFormat.startWords(a.startAt, a.utcOffsetS, zone, today), s.trophies[a.id], chosen) { onOpen(a.id) } }
                }
            }
        }
        if (s.more) part(key = "more") {
            LaunchedEffect(s.activities.size) { vm.more() }
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = FitColors.Muted, strokeWidth = 2.dp) }
        }
    }
    if (picking) FilterSheet(s.sports, s.filter, { picking = false }) { vm.setFilter(it); picking = false }
}

/** This month: how far, how many, and each day of it with a run as a dot along the hills, larger for further. */
@Composable
private fun MonthTop(month: FeedMonth?) {
    if (month == null) return SkyTop(room = 104.dp)
    SkyTop(
        Modifier.testTag(TestTags.FEED_MONTH), room = 112.dp,
        lines = MonthPath,
        dots = remember(month) { month.days.map { SkyDot(it.at, 4.dp + 4.dp * it.size, FitColors.Accent) } + SkyDot(month.today, 5.dp, FitColors.White, pulse = true) },
    ) {
        Text(month.title.resolve(), style = MaterialTheme.typography.displaySmall)
        SkyLineText(month.line.resolve())
    }
}

private val MonthPath = listOf(SkyLine(TrailColor, dotted = true))

@Composable
private fun FilterSheet(sports: List<Sport>, filter: Sport?, onDismiss: () -> Unit, onFilter: (Sport?) -> Unit) {
    FitSheet(title = stringResource(Res.string.activities_filter), onDismiss = onDismiss) {
        (listOf(null) + sports).forEach { sport ->
            FitRow(
                sport?.let { ActivityFormat.sportsLabel(it).resolve() } ?: stringResource(Res.string.activities_filter_all),
                Modifier.semantics { selected = filter == sport }, icon = sport?.let(::sportIcon) ?: FitIcons.Filter,
                onClick = { onFilter(sport) }, trailing = { if (filter == sport) Icon(FitIcons.Check, null, tint = FitColors.Accent) },
            )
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

/** One activity in the feed: what it looked like, its name and when, your note, and its numbers. */
@Composable
internal fun ActivityCard(a: ActivitySummary, units: UnitSystem, over: UiText, trophy: Trophy? = null, chosen: Chosen? = null, onClick: () -> Unit) {
    val marked = chosen?.let { it.id == a.id }
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.ACTIVITY_CARD).marked(marked), onClick = onClick, padding = PaddingValues(0.dp), color = if (marked == true) FitColors.Raised else FitColors.Top) {
        RunMedia(a, Modifier.fillMaxWidth().height(if (a.photos.isNotEmpty()) 240.dp else if (a.polyline != null) 180.dp else 110.dp))
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(a.name.ifBlank { ActivityFormat.sportLabel(a.sport).resolve() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(over.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (trophy != null) TrophyBadge(trophy, size = 44.dp)
            }
            a.note?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            val size = ActivityFormat.size(a, units)?.let { StatValue(it.resolve(), stringResource(if ((a.distanceM ?: 0.0) > 0) Res.string.detail_distance else Res.string.detail_time)) }
            StatGrid((listOfNotNull(size) + mainStats(a, units)).take(3), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
        }
    }
}

private fun Modifier.marked(chosen: Boolean?) = if (chosen == null) this else semantics { selected = chosen }

@Composable
internal fun rememberRoute(polyline: String?): RouteGeometry? = remember(polyline) { polyline?.let { RouteGeometry.of(decodePolyline(it)) } }

internal fun sportIcon(sport: Sport) = when (sport) {
    Sport.STRENGTH -> FitIcons.Dumbbell
    Sport.CYCLING -> FitIcons.Bike
    Sport.SWIMMING -> FitIcons.Wave
    else -> FitIcons.Activity
}
