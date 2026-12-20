package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.WorkoutComparison
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.profile.rememberFileSaver
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_delete
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_not_saved_title
import io.fitplatform.shared.resources.value_spm
import io.fitplatform.shared.resources.workout_back_to_calendar
import io.fitplatform.shared.resources.workout_comparison_not_saved
import io.fitplatform.shared.resources.workout_delete_text
import io.fitplatform.shared.resources.workout_delete_title
import io.fitplatform.shared.resources.workout_edit
import io.fitplatform.shared.resources.workout_estimated_note
import io.fitplatform.shared.resources.workout_is_this_the_run
import io.fitplatform.shared.resources.workout_its_this_run
import io.fitplatform.shared.resources.workout_match_a_run
import io.fitplatform.shared.resources.workout_matched_automatically
import io.fitplatform.shared.resources.workout_matched_by_you
import io.fitplatform.shared.resources.workout_measured_note
import io.fitplatform.shared.resources.workout_metric_distance
import io.fitplatform.shared.resources.workout_metric_on_target
import io.fitplatform.shared.resources.workout_metric_steps_done
import io.fitplatform.shared.resources.workout_metric_time
import io.fitplatform.shared.resources.workout_metric_training_load
import io.fitplatform.shared.resources.workout_move
import io.fitplatform.shared.resources.workout_no_candidates
import io.fitplatform.shared.resources.workout_not_done_on_the_day
import io.fitplatform.shared.resources.workout_not_reached
import io.fitplatform.shared.resources.workout_not_saved
import io.fitplatform.shared.resources.workout_not_this_one
import io.fitplatform.shared.resources.workout_percent
import io.fitplatform.shared.resources.workout_plan_again
import io.fitplatform.shared.resources.workout_race_day
import io.fitplatform.shared.resources.workout_removed
import io.fitplatform.shared.resources.workout_removed_text
import io.fitplatform.shared.resources.workout_repeat_rounds
import io.fitplatform.shared.resources.workout_round
import io.fitplatform.shared.resources.workout_skip
import io.fitplatform.shared.resources.workout_step_by_step
import io.fitplatform.shared.resources.workout_step_done
import io.fitplatform.shared.resources.workout_step_on_target
import io.fitplatform.shared.resources.workout_step_on_target_gap
import io.fitplatform.shared.resources.workout_step_short
import io.fitplatform.shared.resources.workout_steps
import io.fitplatform.shared.resources.workout_steps_of
import io.fitplatform.shared.resources.workout_suggestion_text
import io.fitplatform.shared.resources.workout_title
import io.fitplatform.shared.resources.workout_unmatch
import io.fitplatform.shared.resources.workout_unmatch_run
import io.fitplatform.shared.resources.workout_unmatch_text
import io.fitplatform.shared.resources.workout_unmatch_title
import io.fitplatform.shared.resources.workout_watch_file
import io.fitplatform.shared.resources.workout_which_run
import io.fitplatform.shared.resources.workout_you_skipped_it
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class WorkoutDialog { MOVE, DELETE, PICK_RUN, UNMATCH }

@Composable
fun WorkoutScreen(id: String, onBack: () -> Unit, onOpenActivity: (String) -> Unit, onEdit: () -> Unit) {
    val vm = koinViewModel<WorkoutViewModel> { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()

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

    val subtitle = w?.let { listOfNotNull(TrainingFormat.date(it.scheduledOn, s.today.year), TrainingFormat.roleUnlessNamed(it)).joinedBy().resolve() }
    DetailPage(
        title = w?.definition?.name ?: stringResource(Res.string.workout_title),
        subtitle = subtitle,
        onBack = onBack,
        refreshing = s.refreshing && w != null,
        onRefresh = vm::refresh,
    ) {
        messageItem(s.message, s.messageIsError, vm::dismissMessage)
        when {
            s.gone -> item(key = "gone") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.workout_removed),
                    message = stringResource(Res.string.workout_removed_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.workout_back_to_calendar), onClick = onBack) },
                )
            }
            w == null && (s.loading || s.refreshing) -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            w == null -> item(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.calendar_not_saved_title),
                    message = stringResource(Res.string.workout_not_saved),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
                )
            }
            else -> {
                val state = TrainingFormat.state(w, s.today)
                item(key = "status") { StatusCard(w, state, s.matched, s.units, onOpenActivity) }
                val suggested = s.suggested
                if (suggested != null && w.status == ScheduledWorkoutStatus.PLANNED) {
                    item(key = "suggestion") {
                        FitCard {
                            Text(stringResource(Res.string.workout_is_this_the_run), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(Res.string.workout_suggestion_text),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                            )
                            RunRow(suggested, s.units, onClick = { onOpenActivity(suggested.id) })
                            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FitPrimaryButton(text = stringResource(Res.string.workout_its_this_run), onClick = vm::matchSuggested, enabled = !s.busy, modifier = Modifier.weight(1f))
                                FitSecondaryButton(text = stringResource(Res.string.workout_not_this_one), onClick = vm::declineSuggested, enabled = !s.busy, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                // A comparison lists every step with what was done, so the plain list would repeat it.
                if (w.status != ScheduledWorkoutStatus.COMPLETED || s.comparison == null) {
                    item(key = "steps") { StepsCard(w, s.units) }
                }
                if (w.status == ScheduledWorkoutStatus.COMPLETED) {
                    item(key = "comparison") { ComparisonCard(w, s.comparison, s.comparisonLoading, s.units) }
                }
                item(key = "actions") {
                    Actions(w, s.busy, open = { dialog = it }, onSkip = vm::skip, onUnskip = vm::unskip, onEdit = onEdit, onSaveForWatch = vm::saveForWatch)
                }
            }
        }
    }

    when (dialog) {
        WorkoutDialog.MOVE -> if (w != null) {
            PickDateDialog(
                initial = maxOf(w.scheduledOn, s.today),
                min = s.today,
                max = s.today.plus(DatePeriod(days = 366)),
                onPick = vm::move,
                onDismiss = { dialog = null },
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
        WorkoutDialog.PICK_RUN -> RunPicker(
            candidates = s.candidates,
            units = s.units,
            zone = remember(s.timezone) { s.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault() },
            onPick = { run ->
                dialog = null
                vm.match(run.id)
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
    LaunchedEffect(dialog) { if (dialog == WorkoutDialog.PICK_RUN) vm.loadCandidates() }
}

@Composable
private fun StatusCard(w: PlannedWorkout, state: WorkoutState, matched: ActivitySummary?, units: UnitSystem, onOpenActivity: (String) -> Unit) {
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatePill(state)
            val note = when (state) {
                WorkoutState.DONE -> if (w.matchedBy == MatchMethod.AUTOMATIC) Res.string.workout_matched_automatically else Res.string.workout_matched_by_you
                WorkoutState.MISSED -> Res.string.workout_not_done_on_the_day
                WorkoutState.SKIPPED -> Res.string.workout_you_skipped_it
                WorkoutState.PLANNED -> if (w.kind == ScheduledWorkoutKind.RACE) Res.string.workout_race_day else null
            }?.let { stringResource(it) }
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
            }
        }
        val c = w.compliance
        val time = stringResource(Res.string.workout_metric_time)
        val distance = stringResource(Res.string.workout_metric_distance)
        if (state == WorkoutState.DONE) {
            if (matched != null) {
                Box(Modifier.padding(top = 12.dp)) { RunRow(matched, units, onClick = { onOpenActivity(matched.id) }) }
            }
            if (c != null) {
                val stepsDone = stringResource(Res.string.workout_metric_steps_done)
                val onTarget = stringResource(Res.string.workout_metric_on_target)
                Metrics(
                    buildList {
                        c.durationSeconds?.let { ActivityFormat.duration(it)?.let { v -> add(v to time) } }
                        c.distanceMeters?.let { add(TrainingFormat.distance(it, units).resolve() to distance) }
                        c.stepsCompleted?.let { add(stringResource(Res.string.workout_steps_of, it, c.stepsPlanned) to stepsDone) }
                        c.inTargetPercent?.let { add(stringResource(Res.string.workout_percent, it) to onTarget) }
                    },
                )
                Text(
                    stringResource(Res.string.workout_measured_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val e = w.estimate
            val trainingLoad = stringResource(Res.string.workout_metric_training_load)
            Metrics(
                buildList {
                    e.durationSeconds?.let { add(TrainingFormat.hoursMinutes(it).resolve() to time) }
                    e.distanceMeters?.let { add(TrainingFormat.distance(it, units).resolve() to distance) }
                    e.load?.let { add("$it" to trainingLoad) }
                },
            )
            Text(
                stringResource(Res.string.workout_estimated_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            e.gaps.forEach { gap ->
                Text(TrainingFormat.estimateGap(gap).resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Metrics(values: List<Pair<String, String>>) {
    if (values.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        values.forEach { (value, label) ->
            Column(Modifier.weight(1f)) {
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RunRow(a: ActivitySummary, units: UnitSystem, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(FitIcons.Activity, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(activityLine(a, units).resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(FitIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun StepsCard(w: PlannedWorkout, units: UnitSystem) {
    FitCard {
        SectionHeader(stringResource(Res.string.workout_steps))
        w.definition.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
        }
        WorkoutText.lines(w.definition, units).forEach { line ->
            Row(Modifier.padding(start = (line.depth * 16).dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).heightIn(min = 20.dp).background(intentColor(line.intent), MaterialTheme.shapes.small))
                Text(
                    line.text,
                    style = if (line.intent == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun intentColor(intent: StepIntent?): Color = when (intent) {
    StepIntent.ACTIVE, StepIntent.OTHER -> MaterialTheme.colorScheme.primary
    StepIntent.WARMUP, StepIntent.COOLDOWN -> MaterialTheme.colorScheme.tertiary
    StepIntent.RECOVERY, StepIntent.REST -> MaterialTheme.colorScheme.outline
    null -> Color.Transparent
}

@Composable
private fun ComparisonCard(w: PlannedWorkout, comparison: WorkoutComparison?, loading: Boolean, units: UnitSystem) {
    FitCard {
        SectionHeader(stringResource(Res.string.workout_step_by_step))
        when {
            comparison == null && loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            comparison == null -> Text(
                stringResource(Res.string.workout_comparison_not_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    TrainingFormat.alignment(comparison.summary.alignment).resolve(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                comparison.notes.forEach { note ->
                    Text(TrainingFormat.note(note).resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                comparison.repeats.forEach { r ->
                    Text(
                        stringResource(Res.string.workout_repeat_rounds, r.completed, r.planned),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                comparison.steps.forEachIndexed { i, step ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    StepRow(step, w.definition.sport, units, Modifier.padding(top = if (i == 0) 8.dp else 0.dp))
                }
            }
        }
    }
}

@Composable
private fun StepRow(step: StepComparisonDto, sport: Sport, units: UnitSystem, modifier: Modifier) {
    val planned = WorkoutText.single(WorkoutStep.Single(step.intent, step.duration, step.target), sport, units)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.width(4.dp).heightIn(min = 36.dp).background(intentColor(step.intent), MaterialTheme.shapes.small))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(step.iteration?.let { stringResource(Res.string.workout_round, it) }, planned).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
            )
            val a = step.actual
            if (a == null) {
                Text(stringResource(Res.string.workout_not_reached), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val done = listOfNotNull(
                    ActivityFormat.duration(a.durationSeconds)?.let { UiText.Plain(it) },
                    a.distanceMeters?.let { ActivityFormat.distance(it, units) },
                    ActivityFormat.paceOrSpeed(sport, a.avgSpeedMps, units),
                    a.avgHr?.let { ActivityFormat.bpm(it) },
                    a.avgCadence?.takeIf { sport == Sport.RUNNING }?.let { uiText(Res.string.value_spm, "${it.toInt()}") },
                    a.avgPower?.let { ActivityFormat.watts(it) },
                )
                Text(done.joinedBy().resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val onTarget = step.inTargetPercent?.let { stringResource(Res.string.workout_step_on_target, it) }
                ?: step.inTargetGap?.let { stringResource(Res.string.workout_step_on_target_gap, TrainingFormat.targetGap(it).resolve()) }
            if (onTarget != null) Text(onTarget, style = MaterialTheme.typography.bodySmall)
        }
        if (step.completed) {
            Icon(FitIcons.Check, contentDescription = stringResource(Res.string.workout_step_done), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        } else if (step.actual != null) {
            Text(stringResource(Res.string.workout_step_short), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Actions(
    w: PlannedWorkout,
    busy: Boolean,
    open: (WorkoutDialog) -> Unit,
    onSkip: () -> Unit,
    onUnskip: () -> Unit,
    onEdit: () -> Unit,
    onSaveForWatch: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (w.status) {
            ScheduledWorkoutStatus.PLANNED -> {
                FitSecondaryButton(text = stringResource(Res.string.workout_edit), onClick = onEdit, enabled = !busy, modifier = Modifier.testTag(TestTags.EDIT_WORKOUT))
                FitSecondaryButton(text = stringResource(Res.string.workout_match_a_run), onClick = { open(WorkoutDialog.PICK_RUN) }, enabled = !busy)
                if (w.kind != ScheduledWorkoutKind.RACE) {
                    FitSecondaryButton(text = stringResource(Res.string.workout_move), onClick = { open(WorkoutDialog.MOVE) }, enabled = !busy)
                }
                FitSecondaryButton(text = stringResource(Res.string.workout_watch_file), onClick = onSaveForWatch, enabled = !busy)
                FitSecondaryButton(text = stringResource(Res.string.workout_skip), onClick = onSkip, enabled = !busy)
            }
            ScheduledWorkoutStatus.SKIPPED -> FitSecondaryButton(text = stringResource(Res.string.workout_plan_again), onClick = onUnskip, enabled = !busy)
            ScheduledWorkoutStatus.COMPLETED -> FitSecondaryButton(text = stringResource(Res.string.workout_unmatch_run), onClick = { open(WorkoutDialog.UNMATCH) }, enabled = !busy)
        }
        if (!(w.kind == ScheduledWorkoutKind.RACE && w.planId != null)) {
            TextButton(onClick = { open(WorkoutDialog.DELETE) }, enabled = !busy) {
                Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun RunPicker(candidates: List<ActivitySummary>?, units: UnitSystem, zone: TimeZone, onPick: (ActivitySummary) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.workout_which_run)) },
        text = {
            when {
                candidates == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                candidates.isEmpty() -> Text(
                    stringResource(Res.string.workout_no_candidates),
                )
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(candidates, key = { it.id }) { a ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 10.dp)) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(TrainingFormat.date(ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date), activityLine(a, units))
                                    .joinedBy().resolve(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}
