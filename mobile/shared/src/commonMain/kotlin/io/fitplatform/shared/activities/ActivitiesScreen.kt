package io.fitplatform.shared.activities

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.friends.CheeredRunDto
import io.fitplatform.contracts.api.friends.FriendRunDto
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
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.friends.CommentsSheet
import io.fitplatform.shared.friends.FriendRunCard
import io.fitplatform.shared.friends.FriendsUnderRun
import io.fitplatform.shared.friends.FriendsViewModel
import io.fitplatform.shared.friends.KeepLooking
import io.fitplatform.shared.friends.LiveCard
import io.fitplatform.shared.profile.Avatar
import io.fitplatform.shared.profile.PhotoViewModel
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
import io.fitplatform.shared.resources.friends_comments
import io.fitplatform.shared.resources.home_first_run
import io.fitplatform.shared.resources.tab_activities
import io.fitplatform.shared.trophies.Trophy
import io.fitplatform.shared.trophies.TrophyBadge
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlin.time.Instant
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
fun ActivitiesScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, chosen: Chosen? = null, onRecord: () -> Unit = {}, onOpenPerson: (String) -> Unit = {}) {
    val vm = koinViewModel<ActivitiesViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val friendsVm = koinViewModel<FriendsViewModel>()
    val f by friendsVm.state.collectAsStateWithLifecycle()
    val me by koinInject<ProfileRepository>().let { repo -> remember(repo) { repo.observe() } }.collectAsStateWithLifecycle(null)
    val photo by koinViewModel<PhotoViewModel>().state.collectAsStateWithLifecycle()
    /** The run whose comments are open. */
    var talk by rememberSaveable { mutableStateOf<String?>(null) }

    // Pull new activities whenever the tab comes back to the foreground.
    LifecycleResumeEffect(Unit) {
        vm.sync()
        friendsVm.refresh()
        onPauseOrDispose { }
    }

    val zone = remember(s.timezone) {
        s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    }
    val today = ServerClock.now().toLocalDateTime(zone).date
    // By the week each started in, where it happened: that week's Monday.
    // While older ones are still to come the last week may lack some, and its total with them, so it waits for those.
    val weeks = remember(s.activities, s.more, zone, f.friends?.runs, s.filter) {
        Feed.weeks(s.activities, s.more, f.friends?.runs.orEmpty().takeIf { s.filter == null || s.filter == Sport.RUNNING }.orEmpty(), zone)
    }
    val social = remember(f.friends?.cheers) { f.friends?.cheers.orEmpty().associateBy { it.id } }
    LaunchedEffect(f.raceReady) {
        if (f.raceReady) {
            friendsVm.raceSeen()
            onRecord()
        }
    }

    var picking by rememberSaveable { mutableStateOf(false) }
    KeepLooking(friendsVm, always = false)

    FitPage(
        modifier = modifier,
        refreshing = s.syncing && s.activities.isNotEmpty(),
        onRefresh = { vm.sync(); friendsVm.refresh() },
        bar = {
            PageTitle(s.filter?.let { ActivityFormat.sportsLabel(it).resolve() } ?: stringResource(Res.string.tab_activities))
            if (s.sports.size > 1) RoundButton(FitIcons.Filter, stringResource(Res.string.activities_filter), { picking = true }, Modifier.testTag(TestTags.ACTIVITY_FILTER), content = if (s.filter != null) FitColors.Accent else FitColors.White)
        },
        sky = true,
        top = { SkyTop(room = 104.dp) },
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        // Without a connection the line above says it already.
        if (s.message == null) f.error?.let { messagePart(UiText.Plain(it), true, friendsVm::dismissError) }
        f.friends?.live.orEmpty().forEach { run -> part(key = "live-${run.id}") { LiveCard(run, f.units, f.busy, friendsVm::shout, Modifier.padding(bottom = 14.dp)) } }
        when {
            !s.loaded -> loadingPart()
            weeks.isEmpty() -> part(key = "empty") {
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
                    WeekTitle(monday, today, list.mapNotNull { it.own }, s.units)
                }
                items(list, key = { it.id }, contentType = { if (it.own != null) "card" else "friend" }) { item ->
                    PagePart(Modifier.padding(bottom = 14.dp)) {
                        item.own?.let { a -> ActivityCard(a, me?.displayName.orEmpty(), photo.photo, s.units, ActivityFormat.startWords(a.startAt, a.utcOffsetS, zone, today), s.trophies[a.id], chosen, social[a.id], { talk = a.id }) { onOpen(a.id) } }
                        item.theirs?.let { r ->
                            FriendRunCard(
                                r, s.units, ActivityFormat.startWords(r.startAt, r.utcOffsetS, zone, today), f.busy,
                                onCheer = { friendsVm.cheer(r) }, onSay = { talk = r.id }, onRace = { friendsVm.race(r) },
                                onWho = r.by.takeIf { it.isNotEmpty() }?.let { who -> { onOpenPerson(who) } },
                            )
                        }
                    }
                }
            }
        }
        if (s.more) part(key = "more") {
            LaunchedEffect(s.activities.size) { vm.more() }
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = FitColors.Muted, strokeWidth = 2.dp) }
        }
    }
    talk?.let { id ->
        val theirs = f.friends?.runs?.firstOrNull { it.id == id }
        val title = theirs?.name ?: s.activities.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.friends_comments)
        CommentsSheet(id, title, theirs?.comments ?: social[id]?.comments.orEmpty(), own = theirs == null, f, friendsVm) { talk = null }
    }
    if (picking) FilterSheet(s.sports, s.filter, { picking = false }) { vm.setFilter(it); picking = false }
}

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

/** One of yours or a friend's. */
internal class FeedItem(val own: ActivitySummary? = null, val theirs: FriendRunDto? = null) {
    val id: String get() = own?.id ?: theirs!!.id
    val startAt: Instant get() = own?.startAt ?: theirs!!.startAt
    val utcOffsetS: Int? get() = if (own != null) own.utcOffsetS else theirs!!.utcOffsetS
}

internal object Feed {
    /** Everyone's by the week each started in, by its Monday, the newest first. While [more] of yours are to come, the last week waits for them. */
    fun weeks(own: List<ActivitySummary>, more: Boolean, theirs: List<FriendRunDto>, zone: TimeZone): List<Pair<LocalDate, List<FeedItem>>> {
        fun monday(i: FeedItem) = TrainingFormat.monday(ActivityFormat.localStart(i.startAt, i.utcOffsetS, zone).date)
        val mine = own.map { FeedItem(own = it) }.groupBy(::monday).toList().let { if (more && it.size > 1) it.dropLast(1) else it }.toMap()
        val until = if (more) mine.keys.minOrNull() else null
        val friends = theirs.map { FeedItem(theirs = it) }.groupBy(::monday).filterKeys { until == null || it >= until }
        return (mine.keys + friends.keys).sortedDescending().map { week -> week to (mine[week].orEmpty() + friends[week].orEmpty()).sortedByDescending { it.startAt } }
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
    val run = if (list.isEmpty()) null else ActivityFormat.distanceRound(list.filter { it.sport == Sport.RUNNING }.sumOf { it.distanceM ?: 0.0 }, units)
    SectionTitle(title.resolve(), remark = run?.let { stringResource(Res.string.activities_week_ran, it.resolve()) })
}

/** Whose it is and when: the top of every card in the feed. */
@Composable
internal fun FeedWho(name: String, photo: ImageBitmap?, over: UiText, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(name, photo, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(over.resolve(), style = MaterialTheme.typography.bodySmall, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

/** One of your activities in the feed: you and when, its name, your note, its numbers, and what it looked like. */
@Composable
internal fun ActivityCard(a: ActivitySummary, me: String, photo: ImageBitmap?, units: UnitSystem, over: UiText, trophy: Trophy? = null, chosen: Chosen? = null, friends: CheeredRunDto? = null, onTalk: () -> Unit = {}, onClick: () -> Unit) {
    val marked = chosen?.let { it.id == a.id }
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.ACTIVITY_CARD).marked(marked), onClick = onClick, padding = PaddingValues(0.dp), color = if (marked == true) FitColors.Raised else FitColors.Top) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            FeedWho(me, photo, over) { if (trophy != null) TrophyBadge(trophy, size = 40.dp) }
            Text(a.name.ifBlank { ActivityFormat.sportLabel(a.sport).resolve() }, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            a.note?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            val size = ActivityFormat.size(a, units)?.let { StatValue(it.resolve(), stringResource(if ((a.distanceM ?: 0.0) > 0) Res.string.detail_distance else Res.string.detail_time)) }
            StatGrid((listOfNotNull(size) + mainStats(a, units)).take(3), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
        }
        // Without a photo or a way there is nothing to see.
        if (a.photos.isNotEmpty() || a.polyline != null) RunMedia(a, Modifier.fillMaxWidth().height(if (a.photos.isNotEmpty()) 240.dp else 180.dp))
        if (friends != null) Column(Modifier.fillMaxWidth().clickable(onClick = onTalk).padding(horizontal = 18.dp).padding(bottom = 16.dp)) { FriendsUnderRun(friends) }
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
