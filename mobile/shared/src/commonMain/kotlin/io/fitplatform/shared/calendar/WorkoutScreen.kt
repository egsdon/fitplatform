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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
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
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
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

    // Deleted from here: nothing left to show, so go back to the calendar.
    LaunchedEffect(s.gone) { if (s.gone && deleting) onBack() }

    val subtitle = w?.let { listOfNotNull(TrainingFormat.date(it.scheduledOn, s.today.year), TrainingFormat.roleUnlessNamed(it)).joinToString(" · ") }
    DetailPage(
        title = w?.definition?.name ?: "Workout",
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
                    title = "Workout removed",
                    message = "It was deleted, here or on another device.",
                    action = { FitPrimaryButton(text = "Back to calendar", onClick = onBack) },
                )
            }
            w == null && (s.loading || s.refreshing) -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            w == null -> item(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = "Not saved on this device",
                    message = "This workout needs a connection the first time it opens.",
                    action = { FitPrimaryButton(text = "Try again", onClick = vm::refresh) },
                )
            }
            else -> {
                val state = TrainingFormat.state(w, s.today)
                item(key = "status") { StatusCard(w, state, s.matched, s.units, onOpenActivity) }
                val suggested = s.suggested
                if (suggested != null && w.status == ScheduledWorkoutStatus.PLANNED) {
                    item(key = "suggestion") {
                        FitCard {
                            Text("Is this the run?", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "This run looks like the workout. Match it to mark the workout done and compare them step by step.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                            )
                            RunRow(suggested, s.units, onClick = { onOpenActivity(suggested.id) })
                            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FitPrimaryButton(text = "It's this run", onClick = vm::matchSuggested, enabled = !s.busy, modifier = Modifier.weight(1f))
                                FitSecondaryButton(text = "Not this one", onClick = vm::declineSuggested, enabled = !s.busy, modifier = Modifier.weight(1f))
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
                    Actions(w, s.busy, open = { dialog = it }, onSkip = vm::skip, onUnskip = vm::unskip, onEdit = onEdit)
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
            title = "Delete this workout?",
            text = "It comes off your calendar. This can't be undone.",
            confirm = "Delete",
            onConfirm = {
                deleting = true
                vm.delete()
            },
            onDismiss = { dialog = null },
        )
        WorkoutDialog.UNMATCH -> ConfirmDialog(
            title = "Unmatch this run?",
            text = "The workout goes back to planned, and this run won't be suggested for it again. The run itself stays.",
            confirm = "Unmatch",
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
                WorkoutState.DONE -> if (w.matchedBy == MatchMethod.AUTOMATIC) "Matched automatically" else "Matched by you"
                WorkoutState.MISSED -> "Not done on the day"
                WorkoutState.SKIPPED -> "You skipped it"
                WorkoutState.PLANNED -> if (w.kind == ScheduledWorkoutKind.RACE) "Race day" else null
            }
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
            }
        }
        val c = w.compliance
        if (state == WorkoutState.DONE) {
            if (matched != null) {
                Box(Modifier.padding(top = 12.dp)) { RunRow(matched, units, onClick = { onOpenActivity(matched.id) }) }
            }
            if (c != null) {
                Metrics(
                    buildList {
                        c.durationSeconds?.let { ActivityFormat.duration(it)?.let { v -> add(v to "Time") } }
                        c.distanceMeters?.let { add(TrainingFormat.distance(it, units) to "Distance") }
                        c.stepsCompleted?.let { add("$it of ${c.stepsPlanned}" to "Steps done") }
                        c.inTargetPercent?.let { add("$it %" to "On target") }
                    },
                )
                Text(
                    "Measured from the run. On target is the share of time within each step's target.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val e = w.estimate
            Metrics(
                buildList {
                    e.durationSeconds?.let { add(TrainingFormat.hoursMinutes(it) to "Time") }
                    e.distanceMeters?.let { add(TrainingFormat.distance(it, units) to "Distance") }
                    e.load?.let { add("$it" to "Training load") }
                },
            )
            Text(
                "Estimated from the steps and your paces, not measured.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            e.gaps.forEach { gap ->
                Text(TrainingFormat.estimateGap(gap), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(activityLine(a, units), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(FitIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun StepsCard(w: PlannedWorkout, units: UnitSystem) {
    FitCard {
        SectionHeader("Steps")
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
        SectionHeader("Step by step")
        when {
            comparison == null && loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            comparison == null -> Text(
                "The comparison isn't saved on this device yet. Pull down to load it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    TrainingFormat.alignment(comparison.summary.alignment),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                comparison.notes.forEach { note ->
                    Text(TrainingFormat.note(note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                comparison.repeats.forEach { r ->
                    Text(
                        "Repeat: ${r.completed} of ${r.planned} rounds done",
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
                listOfNotNull(step.iteration?.let { "Round $it" }, planned).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
            )
            val a = step.actual
            if (a == null) {
                Text("Not reached: the run ended before this step.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val done = listOfNotNull(
                    ActivityFormat.duration(a.durationSeconds),
                    a.distanceMeters?.let { ActivityFormat.distance(it, units) },
                    ActivityFormat.paceOrSpeed(sport, a.avgSpeedMps, units),
                    a.avgHr?.let { "$it bpm" },
                    a.avgCadence?.let { "${it.toInt()} spm" }.takeIf { sport == Sport.RUNNING },
                    a.avgPower?.let { "$it W" },
                )
                Text(done.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val onTarget = step.inTargetPercent?.let { "$it % on target" } ?: step.inTargetGap?.let { "On target: ${TrainingFormat.targetGap(it)}" }
            if (onTarget != null) Text(onTarget, style = MaterialTheme.typography.bodySmall)
        }
        if (step.completed) {
            Icon(FitIcons.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        } else if (step.actual != null) {
            Text("Short", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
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
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (w.status) {
            ScheduledWorkoutStatus.PLANNED -> {
                FitSecondaryButton(text = "Edit", onClick = onEdit, enabled = !busy, modifier = Modifier.testTag(TestTags.EDIT_WORKOUT))
                FitSecondaryButton(text = "Match a run", onClick = { open(WorkoutDialog.PICK_RUN) }, enabled = !busy)
                if (w.kind != ScheduledWorkoutKind.RACE) {
                    FitSecondaryButton(text = "Move", onClick = { open(WorkoutDialog.MOVE) }, enabled = !busy)
                }
                FitSecondaryButton(text = "Skip", onClick = onSkip, enabled = !busy)
            }
            ScheduledWorkoutStatus.SKIPPED -> FitSecondaryButton(text = "Plan it again", onClick = onUnskip, enabled = !busy)
            ScheduledWorkoutStatus.COMPLETED -> FitSecondaryButton(text = "Unmatch run", onClick = { open(WorkoutDialog.UNMATCH) }, enabled = !busy)
        }
        if (!(w.kind == ScheduledWorkoutKind.RACE && w.planId != null)) {
            TextButton(onClick = { open(WorkoutDialog.DELETE) }, enabled = !busy) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun RunPicker(candidates: List<ActivitySummary>?, units: UnitSystem, zone: TimeZone, onPick: (ActivitySummary) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which run was it?") },
        text = {
            when {
                candidates == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                candidates.isEmpty() -> Text(
                    "No runs of this sport within a week of the planned day. Import the run in Activities first.",
                )
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(candidates, key = { it.id }) { a ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 10.dp)) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                ActivityFormat.localStart(a.startAt, a.utcOffsetS, zone).date.let { TrainingFormat.date(it) } +
                                    " · " + activityLine(a, units),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
