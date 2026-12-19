package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.editor_add_repeat
import io.fitplatform.shared.resources.editor_add_step
import io.fitplatform.shared.resources.editor_add_step_to_repeat
import io.fitplatform.shared.resources.editor_add_to_calendar
import io.fitplatform.shared.resources.editor_cant_be_changed
import io.fitplatform.shared.resources.editor_day
import io.fitplatform.shared.resources.editor_description
import io.fitplatform.shared.resources.editor_edit_workout
import io.fitplatform.shared.resources.editor_ends_after
import io.fitplatform.shared.resources.editor_estimated_once_saved
import io.fitplatform.shared.resources.editor_from
import io.fitplatform.shared.resources.editor_give_or_take
import io.fitplatform.shared.resources.editor_kept_step
import io.fitplatform.shared.resources.editor_lap_button_note
import io.fitplatform.shared.resources.editor_move_down
import io.fitplatform.shared.resources.editor_move_up
import io.fitplatform.shared.resources.editor_name
import io.fitplatform.shared.resources.editor_name_placeholder
import io.fitplatform.shared.resources.editor_new_workout
import io.fitplatform.shared.resources.editor_notes
import io.fitplatform.shared.resources.editor_pace
import io.fitplatform.shared.resources.editor_remove
import io.fitplatform.shared.resources.editor_remove_substep
import io.fitplatform.shared.resources.editor_repeat
import io.fitplatform.shared.resources.editor_reps
import io.fitplatform.shared.resources.editor_save_changes
import io.fitplatform.shared.resources.editor_sport
import io.fitplatform.shared.resources.editor_step_n
import io.fitplatform.shared.resources.editor_substep
import io.fitplatform.shared.resources.editor_target
import io.fitplatform.shared.resources.editor_times
import io.fitplatform.shared.resources.editor_to
import io.fitplatform.shared.resources.editor_zone_n
import io.fitplatform.shared.resources.editor_zones_note
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.resources.workout_metric_distance
import io.fitplatform.shared.resources.workout_metric_time
import io.fitplatform.shared.resources.workout_steps
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** A new workout of your own on [date] (when [id] is null), or a planned workout's name, sport and steps. */
@Composable
fun WorkoutEditorScreen(id: String?, date: LocalDate?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val vm = koinViewModel<WorkoutEditorViewModel> { parametersOf(id, date) }
    val s by vm.state.collectAsStateWithLifecycle()
    val fieldErrors = s.errors.mapValues { (_, v) -> v.resolve() }
    var pickingDate by remember { mutableStateOf(false) }

    LaunchedEffect(s.savedId) {
        s.savedId?.let {
            vm.opened()
            onSaved(it)
        }
    }

    val form = s.form
    DetailPage(
        title = stringResource(if (s.isNew) Res.string.editor_new_workout else Res.string.editor_edit_workout),
        // A new workout's day is in the form; an existing one's is fixed here (it moves from its own page).
        subtitle = form?.takeUnless { s.isNew }?.let { TrainingFormat.date(it.date, s.today.year).resolve() },
        onBack = onBack,
    ) {
        messageItem(s.message, s.messageIsError, vm::dismissMessage)
        when {
            s.notEditable != null -> item(key = "not-editable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.editor_cant_be_changed),
                    message = s.notEditable!!.resolve(),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_back), onClick = onBack) },
                )
            }
            form == null -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            else -> {
                item(key = "details") {
                    FitCard {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            FitTextField(
                                value = form.name,
                                onValueChange = { v -> vm.update { it.copy(name = v) } },
                                label = stringResource(Res.string.editor_name),
                                placeholder = stringResource(Res.string.editor_name_placeholder),
                                error = fieldErrors["name"],
                                modifier = Modifier.testTag(TestTags.WORKOUT_NAME),
                            )
                            if (s.isNew) {
                                Field(stringResource(Res.string.editor_day), error = fieldErrors["scheduledOn"]) {
                                    FitSecondaryButton(text = TrainingFormat.date(form.date, s.today.year).resolve(), onClick = { pickingDate = true }, icon = FitIcons.Calendar)
                                }
                            }
                            Field(stringResource(Res.string.editor_sport), error = fieldErrors["sport"]) {
                                Chips(WorkoutDrafts.SPORTS, form.sport, { ActivityFormat.sportLabel(it).resolve() }) { sport -> vm.update { it.copy(sport = sport) } }
                            }
                            FitTextField(
                                value = form.description,
                                onValueChange = { v -> vm.update { it.copy(description = v) } },
                                label = stringResource(Res.string.editor_description),
                                error = fieldErrors["description"],
                            )
                        }
                    }
                }
                item(key = "steps-header") {
                    Column {
                        SectionHeader(stringResource(Res.string.workout_steps))
                        fieldErrors["steps"]?.let { ErrorText(it) }
                    }
                }
                itemsIndexed(form.blocks, key = { _, b -> b.key }) { index, block ->
                    BlockEditor(
                        block = block,
                        index = index,
                        count = form.blocks.size,
                        sport = form.sport,
                        units = s.units,
                        errors = fieldErrors,
                        vm = vm,
                    )
                }
                item(key = "add") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FitSecondaryButton(text = stringResource(Res.string.editor_add_step), onClick = vm::addStep, icon = FitIcons.Plus, modifier = Modifier.testTag(TestTags.ADD_STEP))
                        FitSecondaryButton(text = stringResource(Res.string.editor_add_repeat), onClick = vm::addRepeat, icon = FitIcons.Plus)
                    }
                }
                item(key = "save") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.preview?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FitPrimaryButton(
                            text = stringResource(if (s.isNew) Res.string.editor_add_to_calendar else Res.string.editor_save_changes),
                            onClick = vm::save,
                            enabled = !s.busy,
                            loading = s.busy,
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.SAVE_WORKOUT),
                        )
                        Text(
                            stringResource(Res.string.editor_estimated_once_saved),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (pickingDate && form != null) {
        PickDateDialog(
            initial = form.date,
            min = s.today,
            max = s.today.plus(DatePeriod(days = 366)),
            onPick = { d -> vm.update { it.copy(date = d) } },
            onDismiss = { pickingDate = false },
        )
    }
}

@Composable
private fun BlockEditor(
    block: BlockDraft,
    index: Int,
    count: Int,
    sport: Sport,
    units: UnitSystem,
    errors: Map<String, String>,
    vm: WorkoutEditorViewModel,
) {
    val at = "steps[$index]"
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (block is BlockDraft.Repeat) stringResource(Res.string.editor_repeat) else stringResource(Res.string.editor_step_n, index + 1),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { vm.move(block.key, -1) }, enabled = index > 0) {
                Icon(FitIcons.ChevronUp, contentDescription = stringResource(Res.string.editor_move_up))
            }
            IconButton(onClick = { vm.move(block.key, 1) }, enabled = index < count - 1) {
                Icon(FitIcons.ChevronDown, contentDescription = stringResource(Res.string.editor_move_down))
            }
            IconButton(onClick = { vm.remove(block.key) }) {
                Icon(FitIcons.Close, contentDescription = stringResource(Res.string.editor_remove))
            }
        }
        when (block) {
            is BlockDraft.Step -> StepFields(block.step, at, sport, units, errors) { change -> vm.updateStep(block.key, change) }
            is BlockDraft.Repeat -> {
                FitTextField(
                    value = block.count,
                    onValueChange = { vm.setRepeatCount(block.key, it) },
                    label = stringResource(Res.string.editor_times),
                    keyboardType = KeyboardType.Number,
                    error = errors["$at.count"] ?: errors[at] ?: errors["$at.steps"],
                )
                block.steps.forEachIndexed { j, step ->
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.editor_substep, "${'a' + j}"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.remove(step.key) }) {
                            Icon(FitIcons.Close, contentDescription = stringResource(Res.string.editor_remove_substep, "${'a' + j}"))
                        }
                    }
                    StepFields(step, "$at.steps[$j]", sport, units, errors) { change -> vm.updateStep(step.key, change) }
                }
                TextButton(onClick = { vm.addStepToRepeat(block.key) }, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(Res.string.editor_add_step_to_repeat))
                }
            }
            is BlockDraft.Kept -> {
                Text(WorkoutText.step(block.step, sport, units), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(Res.string.editor_kept_step),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                errorsUnder(errors, at).firstOrNull()?.let { ErrorText(it) }
            }
        }
    }
}

@Composable
private fun StepFields(
    step: StepDraft,
    at: String,
    sport: Sport,
    units: UnitSystem,
    errors: Map<String, String>,
    onChange: ((StepDraft) -> StepDraft) -> Unit,
) {
    val unit = WorkoutDrafts.unitLabel(units)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Chips(StepIntent.entries, step.intent, { stringResource(WorkoutDrafts.intentLabel(it)) }) { intent -> onChange { it.copy(intent = intent) } }

        Field(stringResource(Res.string.editor_ends_after), error = errorsUnder(errors, "$at.duration").firstOrNull()) {
            Chips(WorkoutDrafts.durationKinds(sport, step.durationKind), step.durationKind, { stringResource(it.label) }) { kind ->
                onChange { it.copy(durationKind = kind, duration = if (kind == it.durationKind) it.duration else "") }
            }
            when (step.durationKind) {
                DurationKind.TIME -> FitTextField(
                    value = step.duration,
                    onValueChange = { v -> onChange { it.copy(duration = v) } },
                    label = stringResource(Res.string.workout_metric_time),
                    placeholder = "10:00",
                )
                DurationKind.DISTANCE -> FitTextField(
                    value = step.duration,
                    onValueChange = { v -> onChange { it.copy(duration = v) } },
                    label = stringResource(Res.string.workout_metric_distance),
                    placeholder = "1.5",
                    suffix = unit,
                    keyboardType = KeyboardType.Decimal,
                )
                DurationKind.REPS -> FitTextField(
                    value = step.duration,
                    onValueChange = { v -> onChange { it.copy(duration = v.filter(Char::isDigit).take(4)) } },
                    label = stringResource(Res.string.editor_reps),
                    keyboardType = KeyboardType.Number,
                )
                DurationKind.LAP_BUTTON -> Text(
                    stringResource(Res.string.editor_lap_button_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Field(stringResource(Res.string.editor_target), error = errorsUnder(errors, "$at.target").firstOrNull()) {
            Chips(WorkoutDrafts.targetKinds(sport, step.targetKind), step.targetKind, { stringResource(it.label) }) { kind -> onChange { it.copy(targetKind = kind) } }
            when (step.targetKind) {
                TargetKind.OPEN -> Unit
                TargetKind.PACE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitTextField(
                        value = step.pace,
                        onValueChange = { v -> onChange { it.copy(pace = v) } },
                        label = stringResource(Res.string.editor_pace),
                        placeholder = "4:30",
                        suffix = "/$unit",
                        modifier = Modifier.weight(1f),
                    )
                    FitTextField(
                        value = step.tolerance,
                        onValueChange = { v -> onChange { it.copy(tolerance = v.filter(Char::isDigit).take(3)) } },
                        label = stringResource(Res.string.editor_give_or_take),
                        placeholder = "0",
                        suffix = "s",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                TargetKind.HR_ZONE -> Chips((1..5).toList(), step.zone, { stringResource(Res.string.editor_zone_n, it) }) { zone -> onChange { it.copy(zone = zone) } }
                TargetKind.HEART_RATE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitTextField(
                        value = step.hrLow,
                        onValueChange = { v -> onChange { it.copy(hrLow = v.filter(Char::isDigit).take(3)) } },
                        label = stringResource(Res.string.editor_from),
                        suffix = stringResource(Res.string.unit_bpm),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    FitTextField(
                        value = step.hrHigh,
                        onValueChange = { v -> onChange { it.copy(hrHigh = v.filter(Char::isDigit).take(3)) } },
                        label = stringResource(Res.string.editor_to),
                        suffix = stringResource(Res.string.unit_bpm),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (step.targetKind == TargetKind.HR_ZONE) {
                Text(
                    stringResource(Res.string.editor_zones_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        FitTextField(
            value = step.notes,
            onValueChange = { v -> onChange { it.copy(notes = v) } },
            label = stringResource(Res.string.editor_notes),
            error = errors["$at.notes"],
        )
    }
}

/** Messages for [path] and anything inside it (`steps[1]` holds `steps[1].duration.seconds`, not `steps[10]`). */
internal fun <T> errorsUnder(errors: Map<String, T>, path: String): List<T> =
    errors.filterKeys { it == path || it.startsWith("$path.") || it.startsWith("$path[") }.values.toList()

@Composable
private fun ErrorText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
