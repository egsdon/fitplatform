package io.fitplatform.shared.gym

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.SaveGymSessionRequest
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.gym_add_exercise
import io.fitplatform.shared.resources.gym_add_set
import io.fitplatform.shared.resources.gym_edit_title
import io.fitplatform.shared.resources.gym_last_time
import io.fitplatform.shared.resources.gym_name
import io.fitplatform.shared.resources.gym_no_weight
import io.fitplatform.shared.resources.gym_remove
import io.fitplatform.shared.resources.gym_reps
import io.fitplatform.shared.resources.gym_save
import io.fitplatform.shared.resources.gym_set_number
import io.fitplatform.shared.resources.gym_split
import io.fitplatform.shared.resources.gym_time
import io.fitplatform.shared.resources.gym_unnamed_note
import io.fitplatform.shared.resources.gym_use
import io.fitplatform.shared.resources.gym_weight
import io.fitplatform.shared.resources.gym_which
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.resources.unit_lb
import io.fitplatform.shared.resources.unit_seconds_short
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Writing down what you lifted: the watch's own sets to start from, weights and repetitions on wheels. */
@Composable
fun GymEditScreen(id: String, onBack: () -> Unit) {
    val vm = koinViewModel<GymEditViewModel> { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Int?>(null) }
    var setting by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(s.saved) { if (s.saved) onBack() }

    FitPage(
        sky = true,
        top = { SkyTop(hills = SmallHills, room = 132.dp) { SkyTitle(stringResource(Res.string.gym_edit_title), s.day?.let { Dates.dayMonthYear(it).resolve() }) } },
        bar = { BackButton(onBack) },
        scrolledTitle = stringResource(Res.string.gym_edit_title),
    ) {
        if (s.loading) {
            loadingPart()
            return@FitPage
        }
        s.error?.let { part(key = "error") { MessageBanner(it, Modifier.padding(bottom = 12.dp), isError = true) } }
        s.exercises.forEach { e ->
            part(key = "exercise-${e.key}", top = 10.dp, like = "exercise") {
                ExerciseCard(e, s, onName = { naming = e.key }, onSet = { setting = e.key to it }, onAdd = { vm.addSet(e.key) })
            }
        }
        if (s.exercises.size < SaveGymSessionRequest.MAX_EXERCISES) part(key = "add", top = 10.dp) {
            FitSecondaryButton(stringResource(Res.string.gym_add_exercise), { adding = true }, Modifier.fillMaxWidth().testTag(TestTags.GYM_ADD), icon = FitIcons.Plus)
        }
        part(key = "save", top = 18.dp) {
            FitPrimaryButton(stringResource(Res.string.gym_save), vm::save, Modifier.fillMaxWidth().testTag(TestTags.GYM_SAVE), enabled = s.canSave, loading = s.busy)
            if (s.unnamed) SmallNote(stringResource(Res.string.gym_unnamed_note), Modifier.padding(top = 10.dp))
        }
    }

    if (adding) NameSheet(stringResource(Res.string.gym_add_exercise), s.names, null, onDismiss = { adding = false }, onPick = vm::add)
    s.exercises.firstOrNull { it.key == naming }?.let { e ->
        NameSheet(e.name ?: stringResource(Res.string.gym_which), s.names, onRemove = { vm.remove(e.key) }, onDismiss = { naming = null }) { vm.name(e.key, it) }
    }
    setting?.let { (key, index) ->
        val e = s.exercises.firstOrNull { it.key == key }
        val set = e?.sets?.getOrNull(index) ?: return@let
        // Without a weight yet, the wheels start where the last time left off.
        val usual = e.sets.take(index).lastOrNull { it.weightKg != null } ?: s.lastTime(e)?.let { it.getOrNull(index) ?: it.lastOrNull() }
        SetSheet(
            e.name ?: stringResource(Res.string.gym_which), index, set, usual?.weightKg, s.units,
            onUse = { vm.setSet(key, index, it) }, onRemove = { vm.removeSet(key, index) },
            onSplit = if (index > 0) ({ naming = vm.split(key, index) }) else null,
        ) { setting = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseCard(e: DraftExercise, s: GymEditState, onName: () -> Unit, onSet: (Int) -> Unit, onAdd: () -> Unit) {
    val last = s.lastTime(e)
    FitCard(padding = PaddingValues(horizontal = 18.dp)) {
        FitRow(
            e.name ?: stringResource(Res.string.gym_which),
            remark = last?.let { stringResource(Res.string.gym_last_time, GymFormat.sets(it, s.units).resolve()) },
            onClick = onName, titleColor = if (e.name == null) FitColors.Accent else FitColors.White,
        )
        FlowRow(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            e.sets.forEachIndexed { i, set -> FitChip(GymFormat.set(set, s.units).resolve(), false, { onSet(i) }, container = FitColors.Field) }
            FitChip(stringResource(Res.string.gym_add_set), false, onAdd, container = FitColors.Ground)
        }
    }
}

/** What it was: used before, usual, or your own words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameSheet(title: String, names: List<String>, onRemove: (() -> Unit)?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var own by remember { mutableStateOf("") }
    val name = own.trim()
    val shown = remember(names, name) { if (name.isEmpty()) names else names.filter { it.contains(name, ignoreCase = true) } }
    FitSheet(
        title = title, onDismiss = onDismiss, draggable = false,
        buttons = { sheet ->
            if (onRemove != null) FitSecondaryButton(stringResource(Res.string.gym_remove), { sheet.close(onRemove) }, Modifier.weight(1f), container = FitColors.Field)
            FitPrimaryButton(stringResource(Res.string.gym_use), { sheet.close { onPick(name) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = name.isNotEmpty())
        },
    ) { sheet ->
        FitTextField(own, { own = it.take(SaveGymSessionRequest.MAX_NAME) }, stringResource(Res.string.gym_name), Modifier.testTag(TestTags.GYM_NAME))
        FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { n -> FitChip(n, false, { sheet.close { onPick(n) } }, container = FitColors.Field) }
        }
    }
}

/** One set on wheels: the weight, and how many or how long. */
@Composable
private fun SetSheet(
    exercise: String,
    index: Int,
    set: GymSetDto,
    usualKg: Double?,
    units: UnitSystem,
    onUse: (GymSetDto) -> Unit,
    onRemove: () -> Unit,
    onSplit: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val start = remember { GymFormat.onWheels(set.weightKg ?: usualKg, units) }
    val wholes = remember { (0..(if (units == UnitSystem.IMPERIAL) MAX_LB else MAX_KG)).map { "$it" } }
    val fractions = remember { GymFormat.fractions(units) }
    var whole by remember { mutableIntStateOf(start.first.coerceAtMost(wholes.lastIndex)) }
    var fraction by remember { mutableIntStateOf(start.second) }
    var timed by remember { mutableStateOf(set.reps == null) }
    var reps by remember { mutableIntStateOf((set.reps ?: 10).coerceIn(1, MAX_REPS)) }
    var seconds by remember { mutableIntStateOf(((set.seconds ?: 30) / STEP_S * STEP_S).coerceIn(STEP_S, MAX_S)) }
    val shown = whole + fraction / 100.0
    FitSheet(
        title = exercise,
        subtitle = stringResource(Res.string.gym_set_number, index + 1),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitSecondaryButton(stringResource(Res.string.gym_remove), { sheet.close(onRemove) }, Modifier.weight(1f), container = FitColors.Field)
            FitPrimaryButton(
                stringResource(Res.string.gym_use),
                {
                    val kg = if (shown > 0) GymFormat.kg(shown, units) else null
                    sheet.close { onUse(if (timed) GymSetDto(null, kg, seconds) else GymSetDto(reps, kg)) }
                },
                Modifier.weight(1f).testTag(TestTags.PICK_USE),
            )
        },
    ) { sheet ->
        FitSegments(listOf(false to stringResource(Res.string.gym_reps), true to stringResource(Res.string.gym_time)), timed, { timed = it }, container = FitColors.Field)
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.gym_weight), wholes, whole, width = 72.dp) { whole = it },
                WheelColumn(
                    stringResource(Res.string.gym_weight), fractions.map { ".${GymFormat.number(it / 100.0).substringAfter('.', "0")}" }, fractions.indexOf(fraction),
                    stringResource(if (units == UnitSystem.IMPERIAL) Res.string.unit_lb else Res.string.unit_kg), 52.dp,
                ) { fraction = fractions[it] },
                if (timed) WheelColumn(stringResource(Res.string.gym_time), TIMES, seconds / STEP_S - 1, stringResource(Res.string.unit_seconds_short), 64.dp) { seconds = (it + 1) * STEP_S }
                else WheelColumn(stringResource(Res.string.gym_reps), REPS, reps - 1, width = 56.dp) { reps = it + 1 },
            ),
            Modifier.padding(top = 14.dp),
        )
        if (shown == 0.0) SmallNote(stringResource(Res.string.gym_no_weight), Modifier.padding(top = 8.dp))
        if (onSplit != null) Column(Modifier.padding(top = 14.dp)) {
            RowsCard(listOf { FitRow(stringResource(Res.string.gym_split), onClick = { sheet.close(onSplit) }) })
        }
    }
}

private const val MAX_KG = 400
private const val MAX_LB = 900
private const val MAX_REPS = 100
private const val STEP_S = 5
private const val MAX_S = 600
private val REPS = (1..MAX_REPS).map { "$it" }
private val TIMES = (STEP_S..MAX_S step STEP_S).map { "$it" }
private val SmallHills = SkyHills.plain()
