package io.fitplatform.shared.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.contracts.workout.WorkoutValidation
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitStepper
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.PickField
import io.fitplatform.designsystem.PickTile
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TileGrid
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.calendar_about
import io.fitplatform.shared.resources.editor_add_note
import io.fitplatform.shared.resources.editor_add_repeat
import io.fitplatform.shared.resources.editor_add_step
import io.fitplatform.shared.resources.editor_add_step_here
import io.fitplatform.shared.resources.editor_add_to_calendar
import io.fitplatform.shared.resources.editor_cant_be_changed
import io.fitplatform.shared.resources.editor_change_note
import io.fitplatform.shared.resources.editor_day
import io.fitplatform.shared.resources.editor_description
import io.fitplatform.shared.resources.editor_edit_workout
import io.fitplatform.shared.resources.editor_fewer
import io.fitplatform.shared.resources.editor_how_long
import io.fitplatform.shared.resources.editor_kept_step
import io.fitplatform.shared.resources.editor_more
import io.fitplatform.shared.resources.editor_move_down
import io.fitplatform.shared.resources.editor_move_up
import io.fitplatform.shared.resources.editor_name
import io.fitplatform.shared.resources.editor_name_hint
import io.fitplatform.shared.resources.editor_new_workout
import io.fitplatform.shared.resources.editor_note
import io.fitplatform.shared.resources.editor_options
import io.fitplatform.shared.resources.editor_remove
import io.fitplatform.shared.resources.editor_rename
import io.fitplatform.shared.resources.editor_repeat
import io.fitplatform.shared.resources.editor_save_changes
import io.fitplatform.shared.resources.editor_sport
import io.fitplatform.shared.resources.editor_target
import io.fitplatform.shared.resources.editor_use_name
import io.fitplatform.shared.resources.editor_use_note
import io.fitplatform.shared.resources.editor_what_for
import io.fitplatform.shared.resources.pick_day
import io.fitplatform.shared.resources.pick_day_use
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** What is being chosen in a sheet over the editor. Steps are found by their key, so a sheet never holds an old one. */
private sealed interface Choosing {
    data object Name : Choosing
    data object Day : Choosing
    data object Sport : Choosing
    data class Length(val step: Int) : Choosing
    data class Target(val step: Int) : Choosing
    data class Purpose(val step: Int) : Choosing
    data class Note(val step: Int) : Choosing
    data class Options(val entry: Int) : Choosing
}

/**
 * A new workout of your own on [date], beginning as [start] (when [id] is null), or a planned workout's name, sport
 * and steps. Everything but a name or a note is picked.
 */
@Composable
fun WorkoutEditorScreen(id: String?, date: LocalDate?, start: WorkoutStart?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val vm = koinViewModel<WorkoutEditorViewModel> { parametersOf(id, date, start) }
    val s by vm.state.collectAsStateWithLifecycle()
    val errors = s.errors.mapValues { (_, v) -> v.resolve() }
    var choosing by remember { mutableStateOf<Choosing?>(null) }

    LaunchedEffect(s.savedId) {
        s.savedId?.let {
            vm.opened()
            onSaved(it)
        }
    }

    val form = s.form
    val sketch = remember(form, s.units) { form?.let { WorkoutDrafts.sketch(it, s.units) } }
    if (sketch != null) {
        val name = suggestedName(sketch, start ?: WorkoutStart.BLANK).resolve()
        LaunchedEffect(name) { vm.suggestName(name) }
    }

    FitPage(
        top = {
            Box(
                Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = pageTopPadding() + 14.dp, bottom = PanelOverlap + 18.dp),
            ) {
                if (sketch != null && s.notEditable == null) WorkoutPicture(sketch, s.units, height = 104.dp) else Spacer(Modifier.height(20.dp))
            }
        },
        bar = {
            BackButton(onBack)
            PageTitle(stringResource(if (s.isNew) Res.string.editor_new_workout else Res.string.editor_edit_workout))
        },
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        when {
            s.notEditable != null -> part(key = "not-editable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.editor_cant_be_changed),
                    message = s.notEditable!!.resolve(),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_back), onClick = onBack) },
                )
            }
            form == null -> loadingPart()
            else -> {
                part(key = "name") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(form.name, style = headlineFor(form.name))
                            val e = s.estimate
                            val size = listOfNotNull(
                                e?.distanceMeters?.takeIf { it > 0 }?.let { ActivityFormat.distanceRound(it.toDouble(), s.units) },
                                e?.durationSeconds?.let { TrainingFormat.hoursMinutes(it) },
                            )
                            if (size.isNotEmpty()) {
                                Text(uiText(Res.string.calendar_about, size.joinedBy(", ")).resolve(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                            }
                        }
                        RoundButton(FitIcons.More, stringResource(Res.string.editor_rename), { choosing = Choosing.Name }, Modifier.testTag(TestTags.RENAME_WORKOUT), container = FitColors.Raised)
                    }
                    (errors["name"] ?: errors["description"])?.let { FieldError(it) }
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.isNew) {
                            PickField(
                                stringResource(Res.string.editor_day), Dates.comingWords(form.date, s.today).resolve(), { choosing = Choosing.Day },
                                Modifier.weight(1f), icon = FitIcons.Calendar, error = errors["scheduledOn"], container = FitColors.Top,
                            )
                        }
                        PickField(
                            stringResource(Res.string.editor_sport), ActivityFormat.sportLabel(form.sport).resolve(), { choosing = Choosing.Sport },
                            Modifier.weight(1f), error = errors["sport"], container = FitColors.Top,
                        )
                    }
                    errors["steps"]?.let { FieldError(it, Modifier.padding(top = 8.dp)) }
                }
                form.blocks.forEachIndexed { i, block ->
                    part(key = block.key, top = 10.dp) {
                        BlockCard(block, "steps[$i]", form.sport, s.units, errors, vm) { choosing = it }
                    }
                }
                part(key = "add", top = 10.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FitSecondaryButton(stringResource(Res.string.editor_add_step), vm::addStep, Modifier.weight(1f).testTag(TestTags.ADD_STEP), icon = FitIcons.Plus)
                        FitSecondaryButton(stringResource(Res.string.editor_add_repeat), vm::addRepeat, Modifier.weight(1f), icon = FitIcons.Plus)
                    }
                }
                part(key = "save", top = 18.dp) {
                    FitPrimaryButton(
                        stringResource(if (s.isNew) Res.string.editor_add_to_calendar else Res.string.editor_save_changes),
                        vm::save, Modifier.fillMaxWidth().testTag(TestTags.SAVE_WORKOUT), enabled = !s.busy, loading = s.busy,
                    )
                }
            }
        }
    }

    if (form != null) ChoosingSheet(choosing, s, form, vm, { choosing = it })
}

/** "5 × 800 m" for a workout with a repeat, else what it began as, else its sport and length. */
internal fun suggestedName(w: WorkoutDefinition, start: WorkoutStart): UiText {
    val repeat = w.steps.filterIsInstance<WorkoutStep.Repeat>().maxByOrNull { r -> r.count * r.steps.sumOf { s -> (s as? WorkoutStep.Single)?.let { WorkoutWords.seconds(it.duration) } ?: 0 } }
    val main = WorkoutWords.main(w.steps)
    return when {
        repeat != null -> WorkoutWords.label(repeat)
        start != WorkoutStart.BLANK && start != WorkoutStart.INTERVALS && w.sport == start.sport -> uiText(start.title)
        main == null || main.duration is StepDuration.LapButton -> ActivityFormat.sportLabel(w.sport)
        else -> listOf(ActivityFormat.sportLabel(w.sport), WorkoutWords.length(main.duration)).joinedBy(", ")
    }
}

@Composable
private fun BlockCard(
    block: BlockDraft,
    at: String,
    sport: Sport,
    units: UnitSystem,
    errors: Map<String, String>,
    vm: WorkoutEditorViewModel,
    choose: (Choosing) -> Unit,
) {
    FitCard(padding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp)) {
        when (block) {
            is BlockDraft.Step -> StepFields(block.step, sport, units, choose)
            is BlockDraft.Repeat -> {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    HeaderButton(stringResource(Res.string.editor_repeat), FitColors.Accent) { choose(Choosing.Options(block.key)) }
                    FitStepper(
                        block.count.toIntOrNull() ?: WorkoutValidation.REPEAT_MIN, WorkoutValidation.REPEAT_MIN..WorkoutValidation.REPEAT_MAX,
                        { vm.setRepeatCount(block.key, it.toString()) },
                        lessLabel = stringResource(Res.string.editor_fewer), moreLabel = stringResource(Res.string.editor_more),
                    )
                }
                block.steps.forEach { StepFields(it, sport, units, choose) }
            }
            is BlockDraft.Kept -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(WorkoutText.step(block.step, sport, units), Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
                    OptionsButton { choose(Choosing.Options(block.key)) }
                }
                SmallNote(stringResource(Res.string.editor_kept_step), Modifier.padding(horizontal = 4.dp))
            }
        }
        errorsUnder(errors, at).firstOrNull()?.let { FieldError(it, Modifier.padding(top = 4.dp)) }
    }
}

/** A step's purpose with its options, over its two values. */
@Composable
private fun StepFields(step: StepDraft, sport: Sport, units: UnitSystem, choose: (Choosing) -> Unit) {
    val duration = WorkoutDrafts.duration(step, units)
    val target = WorkoutDrafts.target(step, units) ?: StepTarget.Open
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HeaderButton(stringResource(WorkoutWords.purpose(step.intent, sport)), FitColors.White) { choose(Choosing.Purpose(step.key)) }
        OptionsButton { choose(Choosing.Options(step.key)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickField(
            stringResource(Res.string.editor_how_long), duration?.let { WorkoutWords.length(it).resolve() } ?: "–", { choose(Choosing.Length(step.key)) },
            Modifier.weight(1f), icon = null,
        )
        PickField(
            stringResource(Res.string.editor_target),
            WorkoutWords.targetOrNone(WorkoutStep.Single(step.intent, duration ?: StepDuration.LapButton, target), sport, units).resolve().replaceFirstChar { it.uppercase() },
            { choose(Choosing.Target(step.key)) }, Modifier.weight(1f), icon = null,
        )
    }
    if (step.notes.isNotBlank()) SmallNote(step.notes, Modifier.padding(start = 4.dp, top = 6.dp))
}

@Composable
private fun RowScope.HeaderButton(text: String, color: Color, onClick: () -> Unit) = Box(Modifier.weight(1f)) {
    Row(
        Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(FitIcons.ChevronDown, null, Modifier.size(18.dp), tint = FitColors.Muted)
    }
}

@Composable
private fun OptionsButton(onClick: () -> Unit) =
    RoundButton(FitIcons.More, stringResource(Res.string.editor_options), onClick, container = Color.Transparent, content = FitColors.Muted)

private fun WorkoutForm.step(key: Int): StepDraft? = blocks.firstNotNullOfOrNull { b ->
    when (b) {
        is BlockDraft.Step -> b.step.takeIf { b.key == key }
        is BlockDraft.Repeat -> b.steps.firstOrNull { it.key == key }
        is BlockDraft.Kept -> null
    }
}

@Composable
private fun ChoosingSheet(choosing: Choosing?, s: WorkoutEditorState, form: WorkoutForm, vm: WorkoutEditorViewModel, choose: (Choosing?) -> Unit) {
    val close = { choose(null) }
    when (choosing) {
        null -> Unit
        Choosing.Name -> NameSheet(form, s.isNew, vm::rename, close)
        Choosing.Day -> {
            DaySheet(
                title = stringResource(Res.string.pick_day),
                initial = form.date,
                today = s.today,
                min = s.today,
                max = s.today.plus(DatePeriod(days = 366)),
                confirm = { stringResource(Res.string.pick_day_use, Dates.dayMonthLong(it).resolve()) },
                onPick = { day -> vm.update { it.copy(date = day) } },
                onDismiss = close,
                busy = vm::busyDays,
            )
        }
        Choosing.Sport -> FitSheet(title = stringResource(Res.string.editor_sport), onDismiss = close) { sheet ->
            TileGrid(
                WorkoutDrafts.SPORTS.map { sport ->
                    { m: Modifier ->
                        PickTile(ActivityFormat.sportLabel(sport).resolve(), { sheet.close { vm.update { it.copy(sport = sport) } } }, m, selected = sport == form.sport)
                    }
                },
            )
        }
        is Choosing.Length -> form.step(choosing.step)?.let { step ->
            DurationSheet(step, form.sport, s.units, { kind, text -> vm.updateStep(step.key) { it.copy(durationKind = kind, duration = text) } }, close)
        }
        is Choosing.Target -> form.step(choosing.step)?.let { step ->
            TargetSheet(step, form.sport, s.units, s.race, { change -> vm.updateStep(step.key, change) }, close)
        }
        is Choosing.Purpose -> form.step(choosing.step)?.let { step ->
            FitSheet(title = stringResource(Res.string.editor_what_for), onDismiss = close) { sheet ->
                TileGrid(
                    StepIntent.entries.map { intent ->
                        { m: Modifier ->
                            PickTile(
                                stringResource(WorkoutWords.purpose(intent, form.sport)), { sheet.close { vm.updateStep(step.key) { it.copy(intent = intent) } } },
                                m, selected = intent == step.intent,
                            )
                        }
                    },
                )
            }
        }
        is Choosing.Note -> form.step(choosing.step)?.let { step ->
            NoteSheet(step.notes, { text -> vm.updateStep(step.key) { it.copy(notes = text) } }, close)
        }
        is Choosing.Options -> OptionsSheet(choosing.entry, form, vm, choose)
    }
}

/** What can be done with an entry: move it, note something on it, remove it. */
@Composable
private fun OptionsSheet(key: Int, form: WorkoutForm, vm: WorkoutEditorViewModel, choose: (Choosing?) -> Unit) {
    val step = form.step(key)
    val block = form.blocks.firstOrNull { it.key == key }
    val among = if (block != null) form.blocks.map { it.key } else form.blocks.filterIsInstance<BlockDraft.Repeat>().map { r -> r.steps.map { it.key } }.firstOrNull { key in it }.orEmpty()
    val place = among.indexOf(key)
    if (place < 0) return
    val title = when {
        step != null -> stringResource(WorkoutWords.purpose(step.intent, form.sport))
        block is BlockDraft.Repeat -> stringResource(Res.string.editor_repeat)
        else -> stringResource(Res.string.editor_options)
    }
    FitSheet(title = title, onDismiss = { choose(null) }) { sheet ->
        val rows = buildList<@Composable () -> Unit> {
            if (block is BlockDraft.Repeat) add { FitRow(stringResource(Res.string.editor_add_step_here), onClick = { sheet.close { vm.addStepToRepeat(key) } }, icon = FitIcons.Plus) }
            if (step != null) {
                add {
                    FitRow(
                        stringResource(if (step.notes.isBlank()) Res.string.editor_add_note else Res.string.editor_change_note),
                        onClick = { sheet.close { choose(Choosing.Note(key)) } }, icon = FitIcons.More,
                    )
                }
            }
            if (place > 0) add { FitRow(stringResource(Res.string.editor_move_up), onClick = { sheet.close { vm.move(key, -1) } }, icon = FitIcons.ChevronUp) }
            if (place < among.lastIndex) add { FitRow(stringResource(Res.string.editor_move_down), onClick = { sheet.close { vm.move(key, 1) } }, icon = FitIcons.ChevronDown) }
            add { FitRow(stringResource(Res.string.editor_remove), onClick = { sheet.close { vm.remove(key) } }, icon = FitIcons.Close) }
        }
        rows.forEachIndexed { i, row ->
            if (i > 0) RowLine()
            row()
        }
    }
}

@Composable
private fun NameSheet(form: WorkoutForm, isNew: Boolean, onUse: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(form.name) }
    var description by remember { mutableStateOf(form.description) }
    FitSheet(
        title = stringResource(Res.string.editor_rename),
        subtitle = if (isNew) stringResource(Res.string.editor_name_hint) else null,
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.editor_use_name), { sheet.close { onUse(name, description) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE))
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        FitTextField(name, { name = it.take(WorkoutValidation.NAME_MAX) }, stringResource(Res.string.editor_name), Modifier.testTag(TestTags.WORKOUT_NAME), container = FitColors.Field)
        FitTextField(
            description, { description = it.take(WorkoutValidation.DESCRIPTION_MAX) }, stringResource(Res.string.editor_description),
            Modifier.padding(top = 10.dp), container = FitColors.Field,
        )
    }
}

@Composable
private fun NoteSheet(note: String, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(note) }
    FitSheet(
        title = stringResource(Res.string.editor_note),
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.editor_use_note), { sheet.close { onUse(text) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE))
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        FitTextField(text, { text = it.take(WorkoutValidation.NOTES_MAX) }, stringResource(Res.string.editor_note), container = FitColors.Field)
    }
}

/** Messages for [path] and anything inside it (`steps[1]` holds `steps[1].duration.seconds`, not `steps[10]`). */
internal fun <T> errorsUnder(errors: Map<String, T>, path: String): List<T> =
    errors.filterKeys { it == path || it.startsWith("$path.") || it.startsWith("$path[") }.values.toList()
