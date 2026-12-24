package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.plan.HeartRateZoneDto
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.designsystem.DayState
import io.fitplatform.designsystem.DayStateMark
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.RollingText
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatCards
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.WorkoutComparison
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.ActivityTile
import io.fitplatform.shared.gym.GymFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.profile.rememberFileSaver
import io.fitplatform.shared.record.RecordSports
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_delete
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_about
import io.fitplatform.shared.resources.calendar_not_saved_title
import io.fitplatform.shared.resources.date_today
import io.fitplatform.shared.resources.date_tomorrow
import io.fitplatform.shared.resources.garmin_send
import io.fitplatform.shared.resources.gym_last_time
import io.fitplatform.shared.resources.home_start_run
import io.fitplatform.shared.resources.move_dots
import io.fitplatform.shared.resources.move_title
import io.fitplatform.shared.resources.value_spm
import io.fitplatform.shared.resources.workout_back_to_calendar
import io.fitplatform.shared.resources.workout_chart
import io.fitplatform.shared.resources.workout_comparison_not_saved
import io.fitplatform.shared.resources.workout_delete_text
import io.fitplatform.shared.resources.workout_delete_title
import io.fitplatform.shared.resources.workout_distance_small
import io.fitplatform.shared.resources.workout_edit
import io.fitplatform.shared.resources.workout_estimated_note
import io.fitplatform.shared.resources.workout_is_this_the_run
import io.fitplatform.shared.resources.workout_its_this_run
import io.fitplatform.shared.resources.workout_match_a_run
import io.fitplatform.shared.resources.workout_match_an_activity
import io.fitplatform.shared.resources.workout_matched_automatically
import io.fitplatform.shared.resources.workout_matched_by_you
import io.fitplatform.shared.resources.workout_measured_note
import io.fitplatform.shared.resources.workout_move
import io.fitplatform.shared.resources.workout_no_candidates
import io.fitplatform.shared.resources.workout_not_done_on_the_day
import io.fitplatform.shared.resources.workout_not_reached
import io.fitplatform.shared.resources.workout_not_saved
import io.fitplatform.shared.resources.workout_not_this_one
import io.fitplatform.shared.resources.workout_on_target_name
import io.fitplatform.shared.resources.workout_percent
import io.fitplatform.shared.resources.workout_plan_again
import io.fitplatform.shared.resources.workout_race_day
import io.fitplatform.shared.resources.workout_removed
import io.fitplatform.shared.resources.workout_removed_text
import io.fitplatform.shared.resources.workout_repeat_rounds
import io.fitplatform.shared.resources.workout_round
import io.fitplatform.shared.resources.workout_save_file
import io.fitplatform.shared.resources.workout_skip_it
import io.fitplatform.shared.resources.workout_step_by_step
import io.fitplatform.shared.resources.workout_step_name
import io.fitplatform.shared.resources.workout_step_on_target
import io.fitplatform.shared.resources.workout_step_on_target_gap
import io.fitplatform.shared.resources.workout_step_short
import io.fitplatform.shared.resources.workout_step_target
import io.fitplatform.shared.resources.workout_steps
import io.fitplatform.shared.resources.workout_steps_done_small
import io.fitplatform.shared.resources.workout_steps_of
import io.fitplatform.shared.resources.workout_suggestion_text
import io.fitplatform.shared.resources.workout_target
import io.fitplatform.shared.resources.workout_time_small
import io.fitplatform.shared.resources.workout_times
import io.fitplatform.shared.resources.workout_unmatch
import io.fitplatform.shared.resources.workout_unmatch_text
import io.fitplatform.shared.resources.workout_unmatch_title
import io.fitplatform.shared.resources.workout_use_run
import io.fitplatform.shared.resources.workout_wasnt_this_run
import io.fitplatform.shared.resources.workout_which_run
import io.fitplatform.shared.resources.workout_you
import io.fitplatform.shared.resources.workout_you_skipped_it
import io.fitplatform.shared.sky.stretches
import io.fitplatform.shared.sky.workoutHills
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.SmallHills
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class WorkoutDialog { MOVE, DELETE, PICK_RUN, UNMATCH }

/** A workout: what it asks for, and once a run is matched to it, how that went. */
@Composable
fun WorkoutScreen(id: String, onBack: () -> Unit, onOpenActivity: (String) -> Unit, onEdit: () -> Unit, onSetUpWatch: () -> Unit = {}, onStart: () -> Unit = {}) {
    val vm = koinViewModel<WorkoutViewModel> { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val sending = koinViewModel<GarminSendingViewModel>()
    val garmin by sending.state.collectAsStateWithLifecycle()

    // Back from the editor (or anywhere else): fetch again. Not on the first showing, which the view model loads.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (shownBefore) vm.refresh() else shownBefore = true
        onPauseOrDispose { }
    }
    var dialog by remember { mutableStateOf<WorkoutDialog?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val w = s.workout

    // Once downloaded, ask where the watch's file goes; the view model hears back from the saver.
    val save = rememberFileSaver(onDone = vm::watchFileHandled)
    LaunchedEffect(s.watchFile) { s.watchFile?.let(save) }

    // Deleted from here: nothing left to show, so go back to the calendar.
    LaunchedEffect(s.gone) { if (s.gone && deleting) onBack() }

    val zone = remember(s.timezone) { s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault() }
    val comparison = s.comparison?.takeIf { w?.status == ScheduledWorkoutStatus.COMPLETED }
    val targets = remember(comparison) { comparison?.let { TargetChart.of(it.steps) } }
    val trail = remember(w?.definition) { w?.definition?.let { workoutHills(stretches(it)) } }
    FitPage(
        sky = true,
        top = {
            SkyTop(
                hills = trail?.first ?: SmallHills, room = 172.dp, lines = trail?.second.orEmpty(),
            ) { if (w != null && !s.gone) WorkoutTitle(w, s) }
        },
        bar = {
            BackButton(onBack)
            if (w != null && !s.gone) {
                Text(whenWords(w, s.today).resolve(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = FitColors.OnSky, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (w.status == ScheduledWorkoutStatus.COMPLETED) DayStateMark(DayState.DONE)
            }
        },
        refreshing = s.refreshing && w != null,
        onRefresh = vm::refresh,
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        garmin.error?.let { messagePart(UiText.Plain(it), true, sending::dismissError, key = "garmin-error") }
        when {
            s.gone -> part(key = "gone") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.workout_removed),
                    message = stringResource(Res.string.workout_removed_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.workout_back_to_calendar), onClick = onBack) },
                )
            }
            w == null && (s.loading || s.refreshing) -> loadingPart()
            w == null -> part(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.calendar_not_saved_title),
                    message = stringResource(Res.string.workout_not_saved),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
                )
            }
            w.status == ScheduledWorkoutStatus.COMPLETED -> doneParts(w, s, targets, zone, onOpenActivity, vm::setFeeling) { dialog = it }
            else -> plannedParts(w, s, zone, onOpenActivity, onEdit, vm, garmin, sending::workout, onSetUpWatch, onStart) { dialog = it }
        }
    }

    when (dialog) {
        WorkoutDialog.MOVE -> if (w != null) {
            DaySheet(
                title = stringResource(Res.string.move_title, w.title.resolve()),
                subtitle = stringResource(Res.string.move_dots),
                initial = maxOf(w.scheduledOn, s.today).let { if (it == w.scheduledOn) it.plus(DatePeriod(days = 1)) else it },
                today = s.today,
                min = s.today,
                max = s.today.plus(DatePeriod(days = 366)),
                confirm = { moveLabel(it, s.today) },
                onPick = vm::move,
                onDismiss = { dialog = null },
                busy = vm::busyDays,
            )
        }
        WorkoutDialog.DELETE -> ConfirmDialog(
            title = stringResource(Res.string.workout_delete_title),
            text = stringResource(Res.string.workout_delete_text),
            confirm = stringResource(Res.string.action_delete),
            onConfirm = {
                deleting = true
                vm.delete()
            },
            onDismiss = { dialog = null },
        )
        WorkoutDialog.UNMATCH -> ConfirmDialog(
            title = stringResource(Res.string.workout_unmatch_title),
            text = stringResource(Res.string.workout_unmatch_text),
            confirm = stringResource(Res.string.workout_unmatch),
            onConfirm = vm::unmatch,
            onDismiss = { dialog = null },
        )
        WorkoutDialog.PICK_RUN -> RunPicker(s.candidates, s.units, zone, s.today, onPick = { vm.match(it.id) }, onDismiss = { dialog = null })
        null -> Unit
    }
    LaunchedEffect(dialog) { if (dialog == WorkoutDialog.PICK_RUN) vm.loadCandidates() }
}

@Composable
private fun Key(color: androidx.compose.ui.graphics.Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(13.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    }
}

/** "Today, Saturday 19 December". */
private fun whenWords(w: PlannedWorkout, today: LocalDate): UiText {
    val full = Dates.fullDate(w.scheduledOn, today.year)
    val near = when (today.daysUntil(w.scheduledOn)) {
        0 -> uiText(Res.string.date_today)
        1 -> uiText(Res.string.date_tomorrow)
        else -> null
    }
    return listOfNotNull(near, full, TrainingFormat.roleUnlessNamed(w)).joinedBy(", ")
}


/** What it is, and how long and far; once run, how much of it was on target. */
@Composable
private fun WorkoutTitle(w: PlannedWorkout, s: WorkoutUiState) {
    val name = w.title.resolve()
    val percent = w.compliance?.inTargetPercent.takeIf { w.status == ScheduledWorkoutStatus.COMPLETED }
    if (percent != null) {
        RollingText(stringResource(Res.string.workout_percent, percent), style = MaterialTheme.typography.displayMedium)
        SkyLineText(stringResource(Res.string.workout_on_target_name, name), Modifier.testTag(TestTags.SCREEN_TITLE).semantics { heading() })
        return
    }
    val size = listOfNotNull(
        w.estimate.durationSeconds?.let { TrainingFormat.hoursMinutes(it) },
        w.estimate.distanceMeters?.let { m -> ActivityFormat.distanceRound(m.toDouble(), s.units)?.let { uiText(Res.string.calendar_about, it) } },
    ).joinedBy(", ").resolve()
    SkyTitle(name, size.takeIf { it.isNotEmpty() && w.status != ScheduledWorkoutStatus.COMPLETED })
}

private fun LazyListScope.plannedParts(
    w: PlannedWorkout,
    s: WorkoutUiState,
    zone: TimeZone,
    onOpenActivity: (String) -> Unit,
    onEdit: () -> Unit,
    vm: WorkoutViewModel,
    garmin: GarminSendingState,
    send: (String, Boolean) -> Unit,
    onSetUpWatch: () -> Unit,
    onStart: () -> Unit,
    open: (WorkoutDialog) -> Unit,
) {
    val canSend = garmin.canSend(w, s.today)
    val sent = canSend && garmin.sent(w)
    val state = TrainingFormat.state(w, s.today)
    val skipped = w.status == ScheduledWorkoutStatus.SKIPPED
    val startable = !skipped && w.scheduledOn == s.today && w.definition.sport in RecordSports
    part(key = "title") {
        val note = when {
            state == WorkoutState.MISSED -> Res.string.workout_not_done_on_the_day
            state == WorkoutState.SKIPPED -> Res.string.workout_you_skipped_it
            w.kind == ScheduledWorkoutKind.RACE -> Res.string.workout_race_day
            else -> null
        }
        if (note != null) Text(stringResource(note), style = MaterialTheme.typography.bodyLarge, color = FitColors.Accent)
        // One of a plan that was sent goes with it, and is taken off with it.
        if (sent) SentToGarmin(garmin, { send(w.id, false) }.takeIf { w.planId?.let(garmin::sent) != true }, onSetUpWatch, Modifier.padding(top = if (note != null) 12.dp else 0.dp))
        if (startable) FitPrimaryButton(stringResource(Res.string.home_start_run), onStart, Modifier.fillMaxWidth().padding(top = if (note != null || sent) 12.dp else 0.dp).testTag(TestTags.START_WORKOUT))
        Row(Modifier.fillMaxWidth().padding(top = if (startable) 8.dp else if (note != null || sent) 12.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (skipped) {
                FitPrimaryButton(stringResource(Res.string.workout_plan_again), vm::unskip, Modifier.weight(1f), loading = s.busy)
            } else {
                if (canSend && !sent) {
                    val name = stringResource(Res.string.garmin_send)
                    val tagged = Modifier.weight(1f).testTag(TestTags.GARMIN_SEND)
                    if (startable) FitSecondaryButton(name, { send(w.id, true) }, tagged, loading = garmin.busy) else FitPrimaryButton(name, { send(w.id, true) }, tagged, loading = garmin.busy)
                }
                if (w.canMove) FitSecondaryButton(stringResource(Res.string.workout_move), { open(WorkoutDialog.MOVE) }, if (canSend && !sent) Modifier else Modifier.weight(1f), enabled = !s.busy)
            }
        }
    }
    val suggested = s.suggested
    if (suggested != null && !skipped) {
        part(key = "suggestion", top = 20.dp) {
            FitCard {
                Text(stringResource(Res.string.workout_is_this_the_run), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(Res.string.workout_suggestion_text), Modifier.padding(top = 2.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                RunCard(suggested, runTitle(suggested, zone, s.today, s.units), ActivityFormat.line(suggested, s.units), FitColors.Raised) { onOpenActivity(suggested.id) }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // White, not orange: the page's orange button is the watch's.
                    FitSecondaryButton(stringResource(Res.string.workout_its_this_run), vm::matchSuggested, Modifier.weight(1f), enabled = !s.busy)
                    FitSecondaryButton(stringResource(Res.string.workout_not_this_one), vm::declineSuggested, Modifier.weight(1f), enabled = !s.busy)
                }
            }
        }
    }
    part(key = "steps", top = 28.dp) {
        StepsList(w.definition, s.units, s.zones, s.lifted)
        // Walking and running in turns has nothing to hold, so nothing to explain either.
        if (!w.isStrength && w.definition.blocks().flatten().none { it.notes == WorkoutStep.WALK }) {
            SmallNote(stringResource(Res.string.workout_estimated_note), Modifier.padding(top = 12.dp))
            w.estimate.gaps.forEach { SmallNote(TrainingFormat.estimateGap(it).resolve(), Modifier.padding(top = 4.dp)) }
        }
    }
    part(key = "actions", top = 22.dp) {
        val buttons = buildList<@Composable (Modifier) -> Unit> {
            if (!skipped) {
                add { m -> FitSecondaryButton(stringResource(Res.string.workout_edit), onEdit, m.testTag(TestTags.EDIT_WORKOUT), enabled = !s.busy) }
                add { m -> FitSecondaryButton(stringResource(if (w.isStrength) Res.string.workout_match_an_activity else Res.string.workout_match_a_run), { open(WorkoutDialog.PICK_RUN) }, m, enabled = !s.busy) }
                add { m -> FitSecondaryButton(stringResource(Res.string.workout_skip_it), vm::skip, m, enabled = !s.busy) }
                add { m -> FitSecondaryButton(stringResource(Res.string.workout_save_file), vm::saveForWatch, m, enabled = !s.busy) }
            }
            if (w.canDelete) add { m -> FitSecondaryButton(stringResource(Res.string.action_delete), { open(WorkoutDialog.DELETE) }, m, enabled = !s.busy) }
        }
        buttons.chunked(2).forEachIndexed { i, row ->
            Row(Modifier.fillMaxWidth().padding(top = if (i > 0) 8.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
            }
        }
    }
}

/** A plan's race stays with its plan. */
private val PlannedWorkout.canDelete: Boolean get() = !(kind == ScheduledWorkoutKind.RACE && planId != null)

private fun LazyListScope.doneParts(w: PlannedWorkout, s: WorkoutUiState, targets: TargetChart?, zone: TimeZone, onOpenActivity: (String) -> Unit, onFeeling: (RunFeeling) -> Unit, open: (WorkoutDialog) -> Unit) {
    val c = w.compliance
    if (c != null) {
        part(key = "title") {
            StatCards(
                listOfNotNull(
                    c.durationSeconds?.let { ActivityFormat.duration(it) }?.let { StatValue(it, stringResource(Res.string.workout_time_small)) },
                    c.distanceMeters?.let { ActivityFormat.distanceRound(it, s.units) }?.let { StatValue(it.resolve(), stringResource(Res.string.workout_distance_small)) },
                    c.stepsCompleted?.let { StatValue(stringResource(Res.string.workout_steps_of, it, c.stepsPlanned), stringResource(Res.string.workout_steps_done_small)) },
                ),
            )
        }
    }
    if (w.asksFeeling) part(key = "feeling", top = 12.dp) { FeelingCard(null, w.feeling, !s.busy, onFeeling) }
    if (targets != null) {
        part(key = "targets", top = 12.dp) {
            FitCard {
                TargetBars(targets, stringResource(Res.string.workout_chart))
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Key(FitColors.Accent, stringResource(Res.string.workout_you))
                    Key(FitColors.Bar, stringResource(Res.string.workout_target))
                }
            }
        }
    }
    s.matched?.let { run ->
        part(key = "run", top = 18.dp) {
            val how = if (w.matchedBy == MatchMethod.AUTOMATIC) Res.string.workout_matched_automatically else Res.string.workout_matched_by_you
            RunCard(run, runTitle(run, zone, s.today, s.units), uiText(how), FitColors.Top) { onOpenActivity(run.id) }
        }
    }
    part(key = "comparison", top = 28.dp) {
        SectionTitle(stringResource(Res.string.workout_step_by_step), remark = if (s.comparison?.steps.orEmpty().any { it.target is StepTarget.Pace }) WorkoutWords.paceUnit(w.definition.sport, s.units).resolve() else null)
        Comparison(w, s.comparison, s.comparisonLoading, s.units, s.zones)
    }
    part(key = "actions", top = 22.dp) {
        FitSecondaryButton(stringResource(Res.string.workout_wasnt_this_run), { open(WorkoutDialog.UNMATCH) }, Modifier.fillMaxWidth(), enabled = !s.busy)
        if (w.canDelete) FitTextButton(stringResource(Res.string.action_delete), { open(WorkoutDialog.DELETE) }, Modifier.align(Alignment.CenterHorizontally), enabled = !s.busy)
    }
}

/** "Friday, 8.4 km". */
@Composable
private fun runTitle(a: ActivitySummary, zone: TimeZone, today: LocalDate, units: UnitSystem): UiText =
    listOfNotNull(Dates.dayWords(ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date, today), ActivityFormat.size(a, units)).joinedBy(", ")

@Composable
private fun RunCard(a: ActivitySummary, title: UiText, line: UiText, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    FitCard(onClick = onClick, padding = PaddingValues(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), color = color) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ActivityTile(a)
            Column(Modifier.weight(1f)) {
                Text(title.resolve(), style = MaterialTheme.typography.titleMedium)
                Text(line.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

/** The steps in order, a repeat's in a card of their own. */
@Composable
private fun StepsList(definition: WorkoutDefinition, units: UnitSystem, zones: List<HeartRateZoneDto>, /** What was lifted the last time, per exercise. */ lifted: Map<String, List<GymSetDto>>) {
    val sport = definition.sport
    fun paced(steps: List<WorkoutStep>): Boolean = steps.any { if (it is WorkoutStep.Single) it.target is StepTarget.Pace else it is WorkoutStep.Repeat && paced(it.steps) }
    SectionTitle(stringResource(Res.string.workout_steps), remark = if (paced(definition.steps)) WorkoutWords.paceUnit(sport, units).resolve() else null)
    definition.description?.takeIf { it.isNotBlank() }?.let {
        Text(PlanWords.note(it).resolve(), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
    }
    definition.steps.forEach { StepOrRepeat(it, sport, units, zones, lifted, depth = 0) }
}

@Composable
private fun StepOrRepeat(step: WorkoutStep, sport: Sport, units: UnitSystem, zones: List<HeartRateZoneDto>, lifted: Map<String, List<GymSetDto>>, depth: Int) {
    when (step) {
        is WorkoutStep.Single -> StepRow(step, sport, units, zones, lifted, strong = depth > 0)
        is WorkoutStep.Repeat -> FitCard(
            Modifier.padding(vertical = 6.dp),
            padding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            color = if (depth % 2 == 0) FitColors.Top else FitColors.Raised,
        ) {
            Text(stringResource(Res.string.workout_times, step.count), style = MaterialTheme.typography.titleSmall, color = FitColors.Accent)
            step.steps.forEachIndexed { i, inner ->
                if (i > 0) RowLine()
                StepOrRepeat(inner, sport, units, zones, lifted, depth + 1)
            }
        }
    }
}

@Composable
private fun StepRow(step: WorkoutStep.Single, sport: Sport, units: UnitSystem, zones: List<HeartRateZoneDto>, lifted: Map<String, List<GymSetDto>>, strong: Boolean) {
    val purpose = stringResource(WorkoutWords.purpose(step, sport))
    val exercise = step.notes?.takeIf { it.isNotBlank() && it != WorkoutStep.WALK }
    if (sport == Sport.STRENGTH && (exercise != null || step.intent == StepIntent.REST)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) { },
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            val rest = step.intent == StepIntent.REST
            Column(Modifier.weight(1f)) {
                Text(if (rest) purpose else exercise?.let { PlanWords.note(it).resolve() } ?: purpose, style = if (rest) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium, color = if (rest) FitColors.Muted else FitColors.White)
                // "Split squats, each leg" is written down as "Split squats".
                exercise?.let { lifted[it.substringBefore(',').lowercase()] }?.let { SmallNote(stringResource(Res.string.gym_last_time, GymFormat.sets(it, units).resolve())) }
            }
            Text(WorkoutWords.length(step.duration).resolve(), style = if (rest) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleLarge, color = if (rest) FitColors.Muted else FitColors.White)
        }
        return
    }
    val work = step.intent == io.fitplatform.contracts.workout.StepIntent.ACTIVE && step.target != StepTarget.Open
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) { }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(WorkoutWords.length(step.duration).resolve(), style = if (step.duration.isShort) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                Text(purpose, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
            if (step.notes != WorkoutStep.WALK) Column(horizontalAlignment = Alignment.End) {
                Text(
                    WorkoutWords.targetOrNone(step, sport, units).resolve().replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (work && strong) FitColors.Accent else FitColors.White,
                    textAlign = TextAlign.End,
                )
                WorkoutWords.beats(step.target, zones)?.let { Text(it.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
            }
        }
        exercise?.let { SmallNote(it, Modifier.padding(top = 2.dp)) }
    }
}

private val io.fitplatform.contracts.workout.StepDuration.isShort: Boolean
    get() = this is io.fitplatform.contracts.workout.StepDuration.Time || this is io.fitplatform.contracts.workout.StepDuration.Distance || this is io.fitplatform.contracts.workout.StepDuration.Reps

@Composable
private fun Comparison(w: PlannedWorkout, comparison: WorkoutComparison?, loading: Boolean, units: UnitSystem, zones: List<HeartRateZoneDto>) {
    if (comparison == null) {
        if (loading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FitColors.White) }
        } else {
            SmallNote(stringResource(Res.string.workout_comparison_not_saved))
            StepsList(w.definition, units, zones, emptyMap())
        }
        return
    }
    comparison.steps.forEachIndexed { i, step ->
        if (i > 0) RowLine()
        ComparedStep(step, w.definition.sport, units, zones)
    }
    comparison.repeats.forEach { r ->
        SmallNote(stringResource(Res.string.workout_repeat_rounds, r.completed, r.planned), Modifier.padding(top = 8.dp))
    }
    SmallNote(TrainingFormat.alignment(comparison.summary.alignment).resolve(), Modifier.padding(top = 8.dp))
    comparison.notes.forEach { SmallNote(TrainingFormat.note(it).resolve(), Modifier.padding(top = 4.dp)) }
    SmallNote(stringResource(Res.string.workout_measured_note), Modifier.padding(top = 4.dp))
}

/** A step against what was done: its name and the pace run, the target and how much of it was on target. */
@Composable
private fun ComparedStep(step: StepComparisonDto, sport: Sport, units: UnitSystem, zones: List<HeartRateZoneDto>) {
    val purpose = stringResource(WorkoutWords.purpose(step.intent, sport))
    val name = listOfNotNull(
        step.iteration?.let { stringResource(Res.string.workout_round, it) },
        stringResource(Res.string.workout_step_name, purpose, WorkoutWords.length(step.duration).resolve()),
    ).joinToString(" · ")
    val a = step.actual
    // The number the target speaks of: the pace, or the heart rate.
    val byHr = step.target is StepTarget.HeartRate || step.target is StepTarget.HeartRateZone
    val pace = a?.let { ActivityFormat.paceOrSpeedNumber(sport, it.avgSpeedMps, units) }
    val main = if (byHr) a?.avgHr?.let { ActivityFormat.bpm(it) } else pace
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics(mergeDescendants = true) { }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleMedium)
            if (main != null) Text(main.resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge)
        }
        if (a == null) {
            Text(stringResource(Res.string.workout_not_reached), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            return@Column
        }
        val target = WorkoutWords.beats(step.target, zones) ?: WorkoutWords.target(step.target, sport, units)
        val onTarget = step.inTargetPercent?.let { stringResource(Res.string.workout_step_on_target, it) }
            ?: step.inTargetGap?.let { stringResource(Res.string.workout_step_on_target_gap, TrainingFormat.targetGap(it).resolve()) }
        if (target != null || onTarget != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(target?.let { stringResource(Res.string.workout_step_target, it.resolve()) }.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                if (onTarget != null) Text(onTarget, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
        }
        // The rest of what was measured.
        val done = listOfNotNull(
            ActivityFormat.duration(a.durationSeconds)?.let { UiText.Plain(it) },
            a.distanceMeters?.let { ActivityFormat.distance(it, units) },
            if (byHr) ActivityFormat.paceOrSpeedWords(sport, a.avgSpeedMps, units) else a.avgHr?.let { ActivityFormat.bpm(it) },
            a.avgCadence?.takeIf { sport == Sport.RUNNING }?.let { uiText(Res.string.value_spm, "${it.toInt()}") },
            a.avgPower?.let { ActivityFormat.watts(it) },
            if (step.completed) null else uiText(Res.string.workout_step_short),
        )
        Text(done.joinedBy(", ").resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        step.inTargetPercent?.let { FitBar(it / 100f, Modifier.padding(top = 8.dp)) }
    }
}

/** Which run was it? The nearest is picked to begin with. */
@Composable
private fun RunPicker(
    candidates: List<ActivitySummary>?,
    units: UnitSystem,
    zone: TimeZone,
    today: LocalDate,
    onPick: (ActivitySummary) -> Unit,
    onDismiss: () -> Unit,
) {
    var picked by remember { mutableStateOf<String?>(null) }
    val chosen = candidates?.firstOrNull { it.id == picked } ?: candidates?.firstOrNull()
    FitSheet(
        title = stringResource(Res.string.workout_which_run),
        onDismiss = onDismiss,
        buttons = { sheet ->
            if (chosen != null) FitPrimaryButton(stringResource(Res.string.workout_use_run), { sheet.close { onPick(chosen) } }, Modifier.weight(1f))
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, if (chosen == null) Modifier.weight(1f) else Modifier, container = FitColors.Field)
        },
    ) {
        when {
            candidates == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FitColors.White) }
            candidates.isEmpty() -> Text(stringResource(Res.string.workout_no_candidates), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            else -> candidates.forEach { a ->
                val on = a == chosen
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(if (on) FitColors.Field else FitColors.Top)
                        .selectable(on, role = Role.RadioButton) { picked = a.id }
                        .heightIn(min = 72.dp).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ActivityTile(a)
                    Column(Modifier.weight(1f)) {
                        Text(runTitle(a, zone, today, units).resolve(), style = MaterialTheme.typography.titleMedium)
                        Text(ActivityFormat.line(a, units).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                    }
                    if (on) DayStateMark(DayState.DONE)
                }
            }
        }
    }
}
