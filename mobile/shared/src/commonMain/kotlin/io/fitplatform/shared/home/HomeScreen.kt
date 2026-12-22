package io.fitplatform.shared.home

import io.fitplatform.shared.UiText
import io.fitplatform.shared.profile.AvatarButton
import io.fitplatform.shared.progress.RecoveryFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.resources.profile_title
import io.fitplatform.shared.resources.tab_home
import androidx.compose.ui.text.style.TextOverflow
import io.fitplatform.shared.activities.ActivityTile
import io.fitplatform.shared.trophies.NewTrophyCard
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.Streets
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Profile
import io.fitplatform.shared.Dates
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.DaySheet
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WeekCircles
import io.fitplatform.shared.calendar.WorkoutState
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.canMove
import io.fitplatform.shared.calendar.matchedActivities
import io.fitplatform.shared.calendar.moveLabel
import io.fitplatform.shared.calendar.thisWeekWords
import io.fitplatform.shared.calendar.workoutLine
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.profile.GarminStatus
import io.fitplatform.shared.profile.rememberFileSaver
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_not_saved_title
import io.fitplatform.shared.resources.calendar_not_saved_week
import io.fitplatform.shared.resources.calendar_run_may_match
import io.fitplatform.shared.resources.calendar_this_week
import io.fitplatform.shared.resources.date_today
import io.fitplatform.shared.resources.date_tonight
import io.fitplatform.shared.resources.home_how_it_went
import io.fitplatform.shared.resources.home_last_run
import io.fitplatform.shared.resources.home_make_plan
import io.fitplatform.shared.resources.home_next_run
import io.fitplatform.shared.resources.home_no_plan_text
import io.fitplatform.shared.resources.home_no_plan_title
import io.fitplatform.shared.resources.home_offline
import io.fitplatform.shared.resources.home_save_for_watch
import io.fitplatform.shared.resources.home_tomorrow
import io.fitplatform.shared.resources.home_workout
import io.fitplatform.shared.resources.move_dots
import io.fitplatform.shared.resources.move_title
import io.fitplatform.shared.resources.workout_move
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

/** Home: today's workout or run if there is one, how your body is doing, the last run, and how the week stands. */
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenPlanTab: () -> Unit,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onNewPlan: () -> Unit,
    onNewWorkout: (LocalDate) -> Unit,
    onOpenTrophies: () -> Unit = {},
) {
    val vm = koinViewModel<HomeViewModel>()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val newTrophies by vm.newTrophies.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // Once downloaded, ask where the watch's file goes; the view model hears back from the saver.
    val save = rememberFileSaver(onDone = vm::watchFileHandled)
    LaunchedEffect(s.watchFile) { s.watchFile?.let(save) }
    var moving by remember { mutableStateOf<PlannedWorkout?>(null) }
    val zone = remember(profile?.timezone) { zoneOf(profile) }

    // An earlier day's run has a card of its own; today's is in the card about today.
    val lastRun = s.lastRun?.let { it to ActivityFormat.localStart(it.startAt, it.utcOffsetS, zone).date }?.takeIf { it.second != s.today }
    val cards = remember(s.progress, s.today, profile) { s.progress?.let { Insights.of(it, s.today, profile) }.orEmpty() }
    FitPage(
        top = { Streets(Modifier.fillMaxWidth().height(pageTopPadding() + 40.dp + PanelOverlap)) },
        bar = {
            PageTitle(stringResource(Res.string.tab_home))
            profile?.let { AvatarButton(it.displayName, stringResource(Res.string.profile_title), onOpenProfile, Modifier.testTag(TestTags.HOME_PROFILE)) }
        },
        picture = true,
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        if (!s.loaded) {
            loadingPart()
            return@FitPage
        }
        val week = s.week?.takeIf { w -> s.currentPlan != null || s.next != null || w.days.any { it.workouts.isNotEmpty() || it.activities.isNotEmpty() } }
        // A day without a workout or a run has no card, unless there is nothing else to show either.
        val onToday = s.todayDay?.let { it.workouts.isNotEmpty() || it.activities.isNotEmpty() } == true
        val today = onToday || (cards.isEmpty() && week == null && lastRun == null)
        if (today) {
            part(key = "today") {
                FitCard(Modifier.testTag(TestTags.HOME_TODAY), padding = PaddingValues(horizontal = 18.dp, vertical = 18.dp)) {
                    Today(
                        s,
                        evening = remember(s) { Clock.System.now().toLocalDateTime(zone).hour >= 17 },
                        onOpenWorkout, onOpenActivity, onNewPlan,
                        onNewWorkout = { onNewWorkout(s.today) },
                        onSave = vm::saveForWatch,
                        onMove = { moving = it },
                        onRetry = vm::refresh,
                        hint = s.recovery?.let { RecoveryFormat.hint(it, s.today) },
                    )
                }
            }
        }
        val progress = s.progress
        if (progress != null && cards.isNotEmpty()) {
            part(key = "insights", top = if (today) CARD_GAP else 0.dp) { InsightGrid(progress, cards) }
        }
        val first = !today && cards.isEmpty()
        if (newTrophies.isNotEmpty()) {
            part(key = "trophy", top = if (first) 0.dp else CARD_GAP) { NewTrophyCard(newTrophies, s.units, onOpenTrophies) }
        }
        lastRun?.let { (run, day) ->
            part(key = "last-run", top = if (first && newTrophies.isEmpty()) 0.dp else CARD_GAP) { LastRunCard(run, day, s.today, s.units) { onOpenActivity(run.id) } }
        }
        if (week != null) {
            part(key = "week", top = if (first && newTrophies.isEmpty() && lastRun == null) 0.dp else CARD_GAP) {
                val (done, remark) = thisWeekWords(week, s.today, s.units)
                val next = s.next
                FitCard(Modifier.testTag(TestTags.HOME_WEEK), onClick = onOpenPlanTab) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(Res.string.calendar_this_week), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        if (done != null) Text(done.resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        if (remark != null) Text(remark.resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1)
                    }
                    Spacer(Modifier.height(14.dp))
                    WeekCircles(week, s.today, s.units)
                    if (next != null) {
                        RowLine(Modifier.padding(top = 14.dp))
                        NextRow(next, s) { onOpenWorkout(next.id) }
                    }
                }
            }
        }
        part(key = "notes", top = CARD_GAP) {
            val garmin = s.garmin
            if (GarminStatus.needsAttention(garmin)) {
                FitRow("Garmin", remark = GarminStatus.home(garmin, zone, s.today).resolve(), icon = FitIcons.Watch, onClick = onOpenSettings)
            }
            if (s.offline) SmallNote(stringResource(Res.string.home_offline))
        }
    }

    moving?.let { w ->
        DaySheet(
            title = stringResource(Res.string.move_title, w.definition.name),
            subtitle = stringResource(Res.string.move_dots),
            initial = s.today.plus(DatePeriod(days = 1)),
            today = s.today,
            min = s.today,
            max = s.today.plus(DatePeriod(days = 366)),
            confirm = { moveLabel(it, s.today) },
            onPick = { vm.move(w, it) },
            onDismiss = { moving = null },
            busy = vm::busyDays,
        )
    }
}

private fun zoneOf(p: Profile?) = p?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()

/** Between the page's cards. */
private val CARD_GAP = 12.dp

/** The last run, small: its route on a tile, its name, and how far and fast. "Last run: Saturday". */
@Composable
private fun LastRunCard(run: ActivitySummary, day: LocalDate, today: LocalDate, units: UnitSystem, onClick: () -> Unit) {
    FitCard(Modifier.testTag(TestTags.HOME_LAST_RUN), onClick = onClick, padding = PaddingValues(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ActivityTile(run)
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.home_last_run, Dates.dayWords(day, today).resolve()), style = MaterialTheme.typography.labelLarge, color = FitColors.Muted, maxLines = 1)
                Text(run.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ActivityFormat.lineWithSize(run, units).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

/** What is on today, large, and the one or two things to do about it. */
@Composable
private fun Today(
    s: HomeState,
    evening: Boolean,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onNewPlan: () -> Unit,
    onNewWorkout: () -> Unit,
    onSave: (PlannedWorkout) -> Unit,
    onMove: (PlannedWorkout) -> Unit,
    onRetry: () -> Unit,
    hint: UiText? = null,
) {
    val day = s.todayDay
    val workouts = day?.workouts.orEmpty()
    val matched = s.week.matchedActivities()
    val runs = day?.activities.orEmpty().filter { it.id !in matched }
    val toDo = workouts.firstOrNull { TrainingFormat.state(it, s.today) == WorkoutState.PLANNED }
    val done = workouts.firstOrNull { TrainingFormat.state(it, s.today) == WorkoutState.DONE }
    val today = stringResource(Res.string.date_today)
    when {
        toDo != null -> {
            Headline(toDo.definition.name, if (evening) stringResource(Res.string.date_tonight) else today, WorkoutWords.line(toDo, s.units).resolve().replaceFirstChar { it.uppercase() }) { onOpenWorkout(toDo.id) }
            Buttons {
                FitPrimaryButton(stringResource(Res.string.home_save_for_watch), { onSave(toDo) }, Modifier.weight(1f), loading = s.busy)
                if (toDo.canMove) FitSecondaryButton(stringResource(Res.string.workout_move), { onMove(toDo) }, enabled = !s.busy)
            }
            if (toDo.suggestedActivityId != null) {
                FitRow(stringResource(Res.string.calendar_run_may_match), Modifier.padding(top = 8.dp), onClick = { onOpenWorkout(toDo.id) })
            }
            hint?.let { SmallNote(it.resolve(), Modifier.padding(top = 12.dp).testTag(TestTags.HOME_HINT)) }
        }
        done != null -> {
            Headline(done.definition.name, today, workoutLine(done, s.units).resolve()) { onOpenWorkout(done.id) }
            Buttons {
                FitSecondaryButton(stringResource(Res.string.home_how_it_went), { onOpenWorkout(done.id) }, Modifier.weight(1f))
                FitSecondaryButton(stringResource(Res.string.home_workout), onNewWorkout, Modifier.weight(1f), icon = FitIcons.Plus)
            }
        }
        runs.isNotEmpty() -> {
            val run = runs.first()
            Headline(run.name, today, ActivityFormat.lineWithSize(run, s.units).resolve()) { onOpenActivity(run.id) }
            Buttons {
                FitSecondaryButton(stringResource(Res.string.home_how_it_went), { onOpenActivity(run.id) }, Modifier.weight(1f))
                FitSecondaryButton(stringResource(Res.string.home_workout), onNewWorkout, Modifier.weight(1f), icon = FitIcons.Plus)
            }
        }
        s.week == null -> {
            Headline(stringResource(Res.string.calendar_not_saved_title), null, stringResource(Res.string.calendar_not_saved_week))
            Buttons { FitSecondaryButton(stringResource(Res.string.action_try_again), onRetry, Modifier.weight(1f)) }
        }
        else -> {
            Headline(stringResource(Res.string.home_no_plan_title), null, s.next?.let { nextWords(it, s) } ?: stringResource(Res.string.home_no_plan_text))
            Buttons {
                FitPrimaryButton(stringResource(Res.string.home_make_plan), onNewPlan, Modifier.weight(1f))
                FitSecondaryButton(stringResource(Res.string.home_workout), onNewWorkout, icon = FitIcons.Plus)
            }
        }
    }
    // Whatever else the day holds, under what it is about.
    val main = toDo ?: done
    val alsoWorkouts = workouts.filter { it != main }
    val alsoRuns = if (main == null) runs.drop(1) else runs
    if (alsoWorkouts.isNotEmpty() || alsoRuns.isNotEmpty()) {
        Column(Modifier.padding(top = 12.dp)) {
            alsoWorkouts.forEach { w ->
                FitRow(
                    w.definition.name,
                    remark = listOf(TrainingFormat.stateLabel(TrainingFormat.state(w, s.today)), workoutLine(w, s.units)).joinedBy(", ").resolve(),
                    onClick = { onOpenWorkout(w.id) },
                )
            }
            alsoRuns.forEach { a -> FitRow(a.name, remark = ActivityFormat.lineWithSize(a, s.units).resolve(), onClick = { onOpenActivity(a.id) }) }
        }
    }
}

@Composable
private fun Headline(title: String, day: String?, line: String?, onClick: (() -> Unit)? = null) {
    val tap = if (onClick != null) Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick) else Modifier
    Column(Modifier.fillMaxWidth().then(tap)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = headlineFor(title))
            if (day != null) Text(day, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
        }
        if (line != null) Text(line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
    }
}

@Composable
private fun Buttons(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** "Next: Tuesday, Easy run, 8 km". */
@Composable
private fun nextWords(w: PlannedWorkout, s: HomeState): String =
    stringResource(Res.string.home_next_run, Dates.comingWords(w.scheduledOn, s.today).resolve(), WorkoutWords.nameAndSize(w, s.units).resolve())

/** "Tomorrow: Long run, 14 km", leading to it. */
@Composable
private fun NextRow(w: PlannedWorkout, s: HomeState, onClick: () -> Unit) {
    val day = stringResource(Res.string.home_tomorrow, Dates.comingWords(w.scheduledOn, s.today).resolve())
    val what = WorkoutWords.nameAndSize(w, s.units).resolve()
    val strong = MaterialTheme.typography.titleMedium.toSpanStyle()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = FitColors.Muted)) { append("$day ") }
                withStyle(strong) { append(what) }
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
    }
}
