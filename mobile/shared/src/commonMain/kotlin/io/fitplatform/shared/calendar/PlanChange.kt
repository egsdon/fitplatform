package io.fitplatform.shared.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.designsystem.DayPicker
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.domain.Plan
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.advice_change
import io.fitplatform.shared.resources.feeling_easy
import io.fitplatform.shared.resources.feeling_hard
import io.fitplatform.shared.resources.feeling_right
import io.fitplatform.shared.resources.feeling_title
import io.fitplatform.shared.resources.plan_change
import io.fitplatform.shared.resources.plan_change_note
import io.fitplatform.shared.resources.plan_effort
import io.fitplatform.shared.resources.plan_long_run_day
import io.fitplatform.shared.resources.plan_most_time
import io.fitplatform.shared.resources.plan_rest_days
import io.fitplatform.shared.resources.plan_runs_a_week
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** The answers a running plan was built from, to change: the weeks from the next Monday on are then built anew. */
@Composable
internal fun ChangePlanSheet(plan: Plan, onChange: (ReshapePlanRequest) -> Unit, onDismiss: () -> Unit) {
    var s by remember { mutableStateOf(changeForm(plan)) }
    val names = (1..7).map { TrainingFormat.dayName(it).resolve() }
    val initials = names.map { it.take(1) }
    val change = s.changeOf(plan)
    FitSheet(
        title = stringResource(Res.string.plan_change),
        subtitle = stringResource(Res.string.plan_change_note),
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.advice_change), { change?.let { c -> sheet.close { onChange(c) } } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = change != null)
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        HurtsSwitch(s.hurts) { s = s.copy(hurts = it) }
        AnimatedVisibility(s.asksEffort) {
            Column {
                Label(stringResource(Res.string.plan_effort), Modifier.padding(top = 18.dp))
                FitSegments(PlanEffort.entries.map { it to stringResource(effortName(it)) }, s.effort, { s = s.copy(effort = it) }, container = FitColors.Field)
            }
        }
        Label(stringResource(Res.string.plan_runs_a_week), Modifier.padding(top = 18.dp))
        FitSegments(PlanFormState.RUNS.map { it to "$it" }, s.runDaysPerWeek, { s = s.copy(runDaysPerWeek = it) }, container = FitColors.Field)
        Label(stringResource(Res.string.plan_rest_days), Modifier.padding(top = 18.dp))
        DayPicker(initials, names, s.shownRestDays, { d -> s = s.copy(restDays = if (d in s.shownRestDays) s.shownRestDays - d else s.shownRestDays + d) })
        Label(stringResource(Res.string.plan_long_run_day), Modifier.padding(top = 18.dp))
        DayPicker(initials, names, setOf(s.longRunDay), { s = s.copy(longRunDay = it) }, single = true)
        Label(stringResource(Res.string.plan_most_time), Modifier.padding(top = 18.dp))
        MostTime(s.maxRunMinutes, FitColors.Field) { s = s.copy(maxRunMinutes = it) }
        AnimatedVisibility(s.asksHills) { RowsCard(listOf({ HillsSwitch(s.hills) { s = s.copy(hills = it) } }), Modifier.padding(top = 18.dp)) }
    }
}

/** How a hard or long run felt, in one tap. What the plan suggests next listens to it. */
@Composable
internal fun FeelingCard(name: String?, felt: RunFeeling?, enabled: Boolean, onPick: (RunFeeling) -> Unit) = FitCard {
    Text(stringResource(Res.string.feeling_title), style = MaterialTheme.typography.titleMedium)
    if (name != null) Text(name, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    FitSegments(
        listOf(
            RunFeeling.EASY to stringResource(Res.string.feeling_easy), RunFeeling.RIGHT to stringResource(Res.string.feeling_right), RunFeeling.HARD to stringResource(Res.string.feeling_hard),
        ),
        felt, { if (enabled && it != felt) onPick(it) }, Modifier.fillMaxWidth().padding(top = 12.dp), container = FitColors.Raised, tag = { TestTags.feeling(it.name) },
    )
}
