package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlanWeek
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_about
import io.fitplatform.shared.resources.calendar_create_plan
import io.fitplatform.shared.resources.calendar_today
import io.fitplatform.shared.resources.calendar_weeks
import io.fitplatform.shared.resources.calendar_your_plans
import io.fitplatform.shared.resources.coach_max_hr
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.plan_approve
import io.fitplatform.shared.resources.plan_built_from
import io.fitplatform.shared.resources.plan_calculated_from_result
import io.fitplatform.shared.resources.plan_calculated_from_result_method
import io.fitplatform.shared.resources.plan_choose_date
import io.fitplatform.shared.resources.plan_create_draft
import io.fitplatform.shared.resources.plan_discard
import io.fitplatform.shared.resources.plan_discard_draft
import io.fitplatform.shared.resources.plan_discard_text
import io.fitplatform.shared.resources.plan_discard_title
import io.fitplatform.shared.resources.plan_draft_passed
import io.fitplatform.shared.resources.plan_draft_text
import io.fitplatform.shared.resources.plan_fitness_vo2max
import io.fitplatform.shared.resources.plan_from_your_profile
import io.fitplatform.shared.resources.plan_goal
import io.fitplatform.shared.resources.plan_long_run
import io.fitplatform.shared.resources.plan_long_run_day
import io.fitplatform.shared.resources.plan_longest_recent_run
import io.fitplatform.shared.resources.plan_new
import io.fitplatform.shared.resources.plan_new_subtitle
import io.fitplatform.shared.resources.plan_no_paces
import io.fitplatform.shared.resources.plan_no_plans
import io.fitplatform.shared.resources.plan_no_plans_text
import io.fitplatform.shared.resources.plan_none
import io.fitplatform.shared.resources.plan_not_loaded
import io.fitplatform.shared.resources.plan_not_loaded_text
import io.fitplatform.shared.resources.plan_not_set
import io.fitplatform.shared.resources.plan_pause
import io.fitplatform.shared.resources.plan_paused_recently
import io.fitplatform.shared.resources.plan_paused_since
import io.fitplatform.shared.resources.plan_race_day
import io.fitplatform.shared.resources.plan_race_pace
import io.fitplatform.shared.resources.plan_recent_race
import io.fitplatform.shared.resources.plan_recent_race_hint
import io.fitplatform.shared.resources.plan_recent_result
import io.fitplatform.shared.resources.plan_removed
import io.fitplatform.shared.resources.plan_removed_text
import io.fitplatform.shared.resources.plan_rest_days
import io.fitplatform.shared.resources.plan_result_value
import io.fitplatform.shared.resources.plan_resume
import io.fitplatform.shared.resources.plan_resume_fitness
import io.fitplatform.shared.resources.plan_resume_race
import io.fitplatform.shared.resources.plan_running_a_week
import io.fitplatform.shared.resources.plan_running_a_week_now
import io.fitplatform.shared.resources.plan_running_now
import io.fitplatform.shared.resources.plan_running_now_text
import io.fitplatform.shared.resources.plan_runs_a_week
import io.fitplatform.shared.resources.plan_set_max_hr
import io.fitplatform.shared.resources.plan_starts
import io.fitplatform.shared.resources.plan_stop
import io.fitplatform.shared.resources.plan_stop_text
import io.fitplatform.shared.resources.plan_stop_title
import io.fitplatform.shared.resources.plan_target_time
import io.fitplatform.shared.resources.plan_target_time_optional
import io.fitplatform.shared.resources.plan_title
import io.fitplatform.shared.resources.plan_training_paces
import io.fitplatform.shared.resources.plan_week_done
import io.fitplatform.shared.resources.plan_week_fewer_runs
import io.fitplatform.shared.resources.plan_week_n
import io.fitplatform.shared.resources.plan_weeks
import io.fitplatform.shared.resources.plan_you_entered_this
import io.fitplatform.shared.resources.plan_your_time
import io.fitplatform.shared.resources.plan_zone_pace
import io.fitplatform.shared.resources.unit_minutes_short
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class PlanDialog { STOP }

@Composable
fun PlanScreen(id: String, onBack: () -> Unit, onOpenWorkout: (String) -> Unit) {
    val vm = koinViewModel<PlanViewModel> { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<PlanDialog?>(null) }
    var discarding by remember { mutableStateOf(false) }
    val plan = s.plan

    LaunchedEffect(s.gone) { if (s.gone && discarding) onBack() }

    DetailPage(
        title = plan?.let { TrainingFormat.planTitle(it.summary.goal).resolve() } ?: stringResource(Res.string.plan_title),
        subtitle = plan?.let {
            listOf(
                TrainingFormat.planStatus(it.summary.status).resolve(),
                TrainingFormat.range(it.summary.startDate, it.summary.endDate).resolve(),
                pluralStringResource(Res.plurals.count_weeks, it.weeks.size, it.weeks.size),
            ).joinToString(" · ")
        },
        onBack = onBack,
        refreshing = s.loading && plan != null,
        onRefresh = vm::load,
    ) {
        messageItem(s.message, s.messageIsError, vm::dismissMessage)
        when {
            s.gone -> item(key = "gone") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.plan_removed),
                    message = stringResource(Res.string.plan_removed_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_back), onClick = onBack) },
                )
            }
            plan == null && s.loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            plan == null -> item(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.plan_not_loaded),
                    message = stringResource(Res.string.plan_not_loaded_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::load) },
                )
            }
            else -> {
                item(key = "goal") { GoalCard(plan, s.units) }
                if (plan.warnings.isNotEmpty()) {
                    item(key = "warnings") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            plan.warnings.forEach { MessageBanner(it.message) }
                        }
                    }
                }
                item(key = "actions") {
                    PlanActions(plan.summary, s.busy, s.today, onApprove = vm::approve, onPause = vm::pause, onResume = vm::resume) {
                        dialog = PlanDialog.STOP
                    }
                }
                item(key = "inputs") { InputsCard(plan, s.units) }
                item(key = "weeks-header") { SectionHeader(stringResource(Res.string.calendar_weeks)) }
                items(plan.weeks, key = { it.startsOn.toString() }) { week ->
                    // A draft is exactly as generated, so a whole week with fewer runs than asked for is the
                    // generator leaving out easy runs; later, it may be the user's own deletes.
                    val whole = week.startsOn >= plan.summary.startDate && week.startsOn.plus(DatePeriod(days = 6)) <= plan.summary.endDate
                    val runsAsked = plan.inputs.runDaysPerWeek.takeIf { plan.summary.status == PlanStatus.DRAFT && whole }
                    WeekCard(week, plan.summary.status, s.today, s.units, runsAsked, onOpenWorkout)
                }
            }
        }
    }

    if (dialog == PlanDialog.STOP && plan != null) {
        val draft = plan.summary.status == PlanStatus.DRAFT
        ConfirmDialog(
            title = stringResource(if (draft) Res.string.plan_discard_title else Res.string.plan_stop_title),
            text = stringResource(if (draft) Res.string.plan_discard_text else Res.string.plan_stop_text),
            confirm = stringResource(if (draft) Res.string.plan_discard else Res.string.plan_stop),
            onConfirm = {
                discarding = draft
                vm.stop()
            },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun GoalCard(plan: Plan, units: UnitSystem) {
    val p = plan.summary
    FitCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Fact(TrainingFormat.goal(p.goal).resolve(), stringResource(Res.string.plan_goal), Modifier.weight(1f))
            p.raceDate?.let { Fact(TrainingFormat.date(it, p.startDate.year).resolve(), stringResource(Res.string.plan_race_day), Modifier.weight(1f)) }
            p.targetTimeSeconds?.let { Fact(TrainingFormat.clock(it), stringResource(Res.string.plan_target_time), Modifier.weight(1f)) }
        }
        p.goalPaceSecondsPerKm?.let {
            Text(
                stringResource(Res.string.plan_race_pace, TrainingFormat.pace(it, units).resolve()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (p.status == PlanStatus.PAUSED) {
            Text(
                listOf(
                    p.pausedOn?.let { stringResource(Res.string.plan_paused_since, TrainingFormat.date(it).resolve()) } ?: stringResource(Res.string.plan_paused_recently),
                    stringResource(if (p.goal == TrainingGoal.GENERAL_FITNESS) Res.string.plan_resume_fitness else Res.string.plan_resume_race),
                ).joinToString(" "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Fact(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PlanActions(
    plan: PlanSummary,
    busy: Boolean,
    today: LocalDate,
    onApprove: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    when (plan.status) {
        PlanStatus.DRAFT -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (plan.startDate < today) {
                MessageBanner(stringResource(Res.string.plan_draft_passed, TrainingFormat.date(plan.startDate).resolve()))
            } else {
                Text(
                    stringResource(Res.string.plan_draft_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FitPrimaryButton(text = stringResource(Res.string.plan_approve), onClick = onApprove, loading = busy, modifier = Modifier.testTag(TestTags.APPROVE_PLAN))
            }
            FitSecondaryButton(text = stringResource(Res.string.plan_discard_draft), onClick = onStop, enabled = !busy, modifier = Modifier.fillMaxWidth())
        }
        PlanStatus.ACTIVE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitSecondaryButton(text = stringResource(Res.string.plan_pause), onClick = onPause, enabled = !busy, modifier = Modifier.weight(1f))
            FitSecondaryButton(text = stringResource(Res.string.plan_stop), onClick = onStop, enabled = !busy, modifier = Modifier.weight(1f))
        }
        PlanStatus.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitPrimaryButton(text = stringResource(Res.string.plan_resume), onClick = onResume, loading = busy, modifier = Modifier.weight(1f))
            FitSecondaryButton(text = stringResource(Res.string.plan_stop), onClick = onStop, enabled = !busy, modifier = Modifier.weight(1f))
        }
        PlanStatus.COMPLETED, PlanStatus.ABANDONED -> Unit
    }
}

/** What the plan was built from, each with where it came from: entered, the profile, or measured from runs. */
@Composable
private fun InputsCard(plan: Plan, units: UnitSystem) {
    val i = plan.inputs
    FitCard {
        val none = stringResource(Res.string.plan_none)
        val fromResult = stringResource(Res.string.plan_calculated_from_result)
        SectionHeader(stringResource(Res.string.plan_built_from))
        InputRow(stringResource(Res.string.plan_runs_a_week), "${i.runDaysPerWeek}", null)
        InputRow(
            stringResource(Res.string.plan_rest_days),
            i.restDays.map { TrainingFormat.dayName(it).resolve() }.joinToString(", ").ifEmpty { none },
            TrainingFormat.source(i.restDaysSource).resolve(),
        )
        InputRow(stringResource(Res.string.plan_long_run), TrainingFormat.dayName(i.longRunDay).resolve(), null)
        InputRow(
            stringResource(Res.string.plan_running_a_week_now),
            TrainingFormat.hoursMinutes(i.currentWeeklySeconds).resolve(),
            TrainingFormat.source(i.currentWeeklySource).resolve(),
        )
        InputRow(
            stringResource(Res.string.plan_longest_recent_run),
            TrainingFormat.hoursMinutes(i.longestRecentRunSeconds).resolve(),
            TrainingFormat.source(i.longestRecentRunSource).resolve(),
        )
        i.recentResult?.let { r ->
            InputRow(
                stringResource(Res.string.plan_recent_result),
                stringResource(Res.string.plan_result_value, TrainingFormat.distance(r.distanceMeters, units).resolve(), TrainingFormat.clock(r.durationSeconds)),
                stringResource(Res.string.plan_you_entered_this),
            )
        }
        i.vo2max?.let { v ->
            InputRow(
                stringResource(Res.string.plan_fitness_vo2max),
                "$v",
                i.paceMethod?.let { stringResource(Res.string.plan_calculated_from_result_method, it) } ?: fromResult,
            )
        }
        if (i.zonePacesSecondsPerKm.isNotEmpty()) {
            InputRow(
                stringResource(Res.string.plan_training_paces),
                i.zonePacesSecondsPerKm.entries.sortedBy { it.key }
                    .map { (zone, pace) -> stringResource(Res.string.plan_zone_pace, zone, TrainingFormat.pace(pace, units).resolve()) }.joinToString("\n"),
                fromResult,
            )
        } else {
            InputRow(stringResource(Res.string.plan_training_paces), none, stringResource(Res.string.plan_no_paces))
        }
        InputRow(
            stringResource(Res.string.coach_max_hr),
            i.maxHr?.let { stringResource(Res.string.value_bpm, "$it") } ?: stringResource(Res.string.plan_not_set),
            stringResource(if (i.maxHr != null) Res.string.plan_from_your_profile else Res.string.plan_set_max_hr),
        )
    }
}

@Composable
private fun InputRow(label: String, value: String, source: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(140.dp))
        Column(Modifier.weight(1f)) {
            Text(value, style = MaterialTheme.typography.bodyMedium)
            source?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun WeekCard(
    week: PlanWeek,
    status: PlanStatus,
    today: LocalDate,
    units: UnitSystem,
    runsAsked: Int?,
    onOpenWorkout: (String) -> Unit,
) {
    val end = week.startsOn.plus(DatePeriod(days = 6))
    FitCard {
        Text(
            listOfNotNull(week.index?.let { stringResource(Res.string.plan_week_n, it + 1) }, week.phase?.let { TrainingFormat.phase(it).resolve() }).joinToString(" · "),
            style = MaterialTheme.typography.titleSmall,
        )
        val planned = listOfNotNull(TrainingFormat.volumeTime(week.planned), TrainingFormat.volumeDistance(week.planned, units))
        val volume = listOfNotNull(
            TrainingFormat.range(week.startsOn, end),
            planned.takeIf { it.isNotEmpty() }?.let { uiText(Res.string.calendar_about, UiText.Joined(it, ", ")) },
            TrainingFormat.volumeTime(week.actual)?.takeIf { status != PlanStatus.DRAFT && week.startsOn <= today }
                ?.let { uiText(Res.string.plan_week_done, it) },
        ).joinedBy()
        Text(volume.resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val runs = week.workouts.size
        if (runsAsked != null && runs < runsAsked && week.workouts.none { it.role == WorkoutRole.RACE }) {
            Text(
                stringResource(Res.string.plan_week_fewer_runs, runs, runsAsked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            week.workouts.forEach { w ->
                val row: @Composable () -> Unit = {
                    Row(Modifier.padding(vertical = 6.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            TrainingFormat.shortDayName(w.scheduledOn.dayOfWeek).resolve(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(40.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(w.definition.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(workoutLine(w, units).resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (status != PlanStatus.DRAFT) StatePill(TrainingFormat.state(w, today))
                    }
                }
                // A draft's workouts aren't on the calendar yet: nothing to open.
                if (status == PlanStatus.DRAFT) {
                    row()
                } else {
                    Surface(onClick = { onOpenWorkout(w.id) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) { row() }
                }
            }
        }
    }
}

@Composable
fun PlansScreen(onBack: () -> Unit, onOpenPlan: (String) -> Unit, onNewPlan: () -> Unit) {
    val vm = koinViewModel<PlansViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.load()
        onPauseOrDispose { }
    }
    DetailPage(title = stringResource(Res.string.calendar_your_plans), onBack = onBack, refreshing = s.loading && s.plans.isNotEmpty(), onRefresh = vm::load) {
        s.message?.let { item(key = "message") { MessageBanner(it.resolve(), isError = true) } }
        when {
            s.plans.isEmpty() && s.loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            s.plans.isEmpty() -> item(key = "empty") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.plan_no_plans),
                    message = stringResource(Res.string.plan_no_plans_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.calendar_create_plan), onClick = onNewPlan) },
                )
            }
            else -> {
                // A draft can be made while another plan runs; approving it asks to stop that one first.
                item(key = "new") { FitSecondaryButton(text = stringResource(Res.string.calendar_create_plan), onClick = onNewPlan, icon = FitIcons.Plus) }
                items(s.plans, key = { it.id }) { p ->
                    FitCard(onClick = { onOpenPlan(p.id) }) {
                        Text(TrainingFormat.planTitle(p.goal).resolve(), style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOf(TrainingFormat.planStatus(p.status), TrainingFormat.range(p.startDate, p.endDate)).joinedBy().resolve(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private enum class FormDialog { RACE_DATE, START_DATE }

@Composable
fun PlanDraftScreen(onBack: () -> Unit, onCreated: (String) -> Unit) {
    val vm = koinViewModel<PlanDraftViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<FormDialog?>(null) }
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }

    LaunchedEffect(s.createdPlanId) {
        s.createdPlanId?.let {
            vm.opened()
            onCreated(it)
        }
    }

    val fieldErrors = s.errors.mapValues { (_, v) -> v.resolve() }
    DetailPage(title = stringResource(Res.string.plan_new), subtitle = stringResource(Res.string.plan_new_subtitle), onBack = onBack) {
        s.message?.let { item(key = "message") { MessageBanner(it.resolve(), isError = true) } }
        item(key = "goal") {
            Field(stringResource(Res.string.plan_goal), fieldErrors["goal"]) {
                Chips(TrainingGoal.entries, s.goal, { TrainingFormat.goal(it).resolve() }) { g -> vm.update { it.copy(goal = g) } }
            }
        }
        if (TrainingFormat.isRace(s.goal)) {
            item(key = "race") {
                Field(stringResource(Res.string.plan_race_day), fieldErrors["raceDate"]) {
                    OutlinedButton(onClick = { dialog = FormDialog.RACE_DATE }) {
                        Text(s.raceDate?.let { TrainingFormat.date(it, today.year).resolve() } ?: stringResource(Res.string.plan_choose_date))
                    }
                }
            }
            item(key = "target") {
                FitTextField(
                    value = s.targetTime,
                    onValueChange = { v -> vm.update { it.copy(targetTime = v) } },
                    label = stringResource(Res.string.plan_target_time_optional),
                    placeholder = if (s.goal == TrainingGoal.FIVE_K) "24:30" else "1:45:00",
                    error = fieldErrors["targetTimeSeconds"],
                )
            }
        } else {
            item(key = "weeks") {
                FitTextField(
                    value = s.weeks,
                    onValueChange = { v -> vm.update { it.copy(weeks = v.filter(Char::isDigit).take(2)) } },
                    label = stringResource(Res.string.plan_weeks),
                    keyboardType = KeyboardType.Number,
                    error = fieldErrors["weeks"],
                )
            }
        }
        item(key = "start") {
            Field(stringResource(Res.string.plan_starts), fieldErrors["startDate"]) {
                OutlinedButton(onClick = { dialog = FormDialog.START_DATE }) {
                    Text(s.startDate?.let { TrainingFormat.date(it, today.year).resolve() } ?: stringResource(Res.string.calendar_today))
                }
            }
        }
        item(key = "runs") {
            Field(stringResource(Res.string.plan_runs_a_week), fieldErrors["runDaysPerWeek"]) {
                Chips((3..6).toList(), s.runDaysPerWeek, { "$it" }) { n -> vm.update { it.copy(runDaysPerWeek = n) } }
            }
        }
        item(key = "long") {
            Field(stringResource(Res.string.plan_long_run_day), fieldErrors["longRunDay"]) {
                Chips((1..7).toList(), s.longRunDay, { TrainingFormat.shortDayName(it).resolve() }) { d -> vm.update { it.copy(longRunDay = d) } }
            }
        }
        item(key = "rest") {
            Field(
                stringResource(Res.string.plan_rest_days),
                fieldErrors["restDays"],
                hint = if (s.restDays == null) stringResource(Res.string.plan_from_your_profile) else null,
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(selected = d in s.shownRestDays, onClick = { vm.toggleRestDay(d) }, label = { Text(TrainingFormat.shortDayName(d).resolve()) })
                    }
                }
            }
        }
        item(key = "now-header") {
            Column {
                SectionHeader(stringResource(Res.string.plan_running_now))
                Text(
                    stringResource(Res.string.plan_running_now_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "weekly") {
            FitTextField(
                value = s.weeklyMinutes,
                onValueChange = { v -> vm.update { it.copy(weeklyMinutes = v.filter(Char::isDigit).take(4)) } },
                label = stringResource(Res.string.plan_running_a_week),
                suffix = stringResource(Res.string.unit_minutes_short),
                keyboardType = KeyboardType.Number,
                error = fieldErrors["currentWeeklySeconds"],
            )
        }
        item(key = "longest") {
            FitTextField(
                value = s.longestMinutes,
                onValueChange = { v -> vm.update { it.copy(longestMinutes = v.filter(Char::isDigit).take(3)) } },
                label = stringResource(Res.string.plan_longest_recent_run),
                suffix = stringResource(Res.string.unit_minutes_short),
                keyboardType = KeyboardType.Number,
                error = fieldErrors["longestRecentRunSeconds"],
            )
        }
        item(key = "result") {
            Field(
                stringResource(Res.string.plan_recent_race),
                fieldErrors["recentResult"],
                hint = stringResource(Res.string.plan_recent_race_hint),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = s.resultDistance == null, onClick = { vm.update { it.copy(resultDistance = null) } }, label = { Text(stringResource(Res.string.plan_none)) })
                    ResultDistance.entries.forEach { d ->
                        FilterChip(selected = s.resultDistance == d, onClick = { vm.update { it.copy(resultDistance = d) } }, label = { Text(stringResource(d.label)) })
                    }
                }
            }
        }
        if (s.resultDistance != null) {
            item(key = "result-time") {
                FitTextField(
                    value = s.resultTime,
                    onValueChange = { v -> vm.update { it.copy(resultTime = v) } },
                    label = stringResource(Res.string.plan_your_time),
                    placeholder = "24:30",
                    error = fieldErrors["recentResult"],
                )
            }
        }
        item(key = "submit") {
            FitPrimaryButton(
                text = stringResource(Res.string.plan_create_draft),
                onClick = vm::submit,
                loading = s.submitting,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.CREATE_DRAFT),
            )
        }
    }

    when (dialog) {
        FormDialog.RACE_DATE -> PickDateDialog(
            initial = s.raceDate ?: today.plus(DatePeriod(days = 84)),
            min = today,
            max = today.plus(DatePeriod(days = 365 + 24 * 7)),
            onPick = { d -> vm.update { it.copy(raceDate = d) } },
            onDismiss = { dialog = null },
        )
        FormDialog.START_DATE -> PickDateDialog(
            initial = s.startDate ?: today,
            min = today,
            max = today.plus(DatePeriod(days = 365)),
            onPick = { d -> vm.update { it.copy(startDate = d.takeIf { it != today }) } },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

@Composable
internal fun Field(label: String, error: String?, hint: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        content()
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun <T> Chips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}
