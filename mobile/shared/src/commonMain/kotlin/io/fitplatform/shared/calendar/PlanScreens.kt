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
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Clock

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
        title = plan?.let { TrainingFormat.planTitle(it.summary.goal) } ?: "Plan",
        subtitle = plan?.let {
            "${TrainingFormat.planStatus(it.summary.status)} · ${TrainingFormat.range(it.summary.startDate, it.summary.endDate)} · " +
                "${it.weeks.size} weeks"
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
                    title = "Plan removed",
                    message = "This draft was discarded, here or on another device.",
                    action = { FitPrimaryButton(text = "Back", onClick = onBack) },
                )
            }
            plan == null && s.loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            plan == null -> item(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = "Plan not loaded",
                    message = "Plans need a connection.",
                    action = { FitPrimaryButton(text = "Try again", onClick = vm::load) },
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
                item(key = "weeks-header") { SectionHeader("Weeks") }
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
            title = if (draft) "Discard this draft?" else "Stop this plan?",
            text = if (draft) {
                "The draft is deleted. You can create another one at any time."
            } else {
                "Its workouts from today on come off your calendar. Workouts already done stay, with your runs. This can't be undone."
            },
            confirm = if (draft) "Discard" else "Stop plan",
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
            Fact(TrainingFormat.goal(p.goal), "Goal", Modifier.weight(1f))
            p.raceDate?.let { Fact(TrainingFormat.date(it, p.startDate.year), "Race day", Modifier.weight(1f)) }
            p.targetTimeSeconds?.let { Fact(TrainingFormat.clock(it), "Target time", Modifier.weight(1f)) }
        }
        p.goalPaceSecondsPerKm?.let {
            Text(
                "Race pace ${TrainingFormat.pace(it, units)}, calculated from the target time.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (p.status == PlanStatus.PAUSED) {
            Text(
                "Paused since ${p.pausedOn?.let { TrainingFormat.date(it) } ?: "recently"}. " +
                    if (p.goal == TrainingGoal.GENERAL_FITNESS) {
                        "When you resume, the weeks not started yet move to start next Monday."
                    } else {
                        "The race day stays: when you resume, workouts planned during the pause count as missed."
                    },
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
                MessageBanner("This draft started on ${TrainingFormat.date(plan.startDate)}, which has passed. Discard it and create a new one.")
            } else {
                Text(
                    "Nothing is on your calendar yet. Review the weeks below, then approve to add the workouts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FitPrimaryButton(text = "Approve and add to calendar", onClick = onApprove, loading = busy, modifier = Modifier.testTag(TestTags.APPROVE_PLAN))
            }
            FitSecondaryButton(text = "Discard draft", onClick = onStop, enabled = !busy, modifier = Modifier.fillMaxWidth())
        }
        PlanStatus.ACTIVE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitSecondaryButton(text = "Pause", onClick = onPause, enabled = !busy, modifier = Modifier.weight(1f))
            FitSecondaryButton(text = "Stop plan", onClick = onStop, enabled = !busy, modifier = Modifier.weight(1f))
        }
        PlanStatus.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FitPrimaryButton(text = "Resume", onClick = onResume, loading = busy, modifier = Modifier.weight(1f))
            FitSecondaryButton(text = "Stop plan", onClick = onStop, enabled = !busy, modifier = Modifier.weight(1f))
        }
        PlanStatus.COMPLETED, PlanStatus.ABANDONED -> Unit
    }
}

/** What the plan was built from, each with where it came from: entered, the profile, or measured from runs. */
@Composable
private fun InputsCard(plan: Plan, units: UnitSystem) {
    val i = plan.inputs
    FitCard {
        SectionHeader("Built from")
        InputRow("Runs a week", "${i.runDaysPerWeek}", null)
        InputRow("Rest days", i.restDays.joinToString(", ") { TrainingFormat.dayName(it) }.ifEmpty { "None" }, TrainingFormat.source(i.restDaysSource))
        InputRow("Long run", TrainingFormat.dayName(i.longRunDay), null)
        InputRow("Running a week now", TrainingFormat.hoursMinutes(i.currentWeeklySeconds), TrainingFormat.source(i.currentWeeklySource))
        InputRow("Longest recent run", TrainingFormat.hoursMinutes(i.longestRecentRunSeconds), TrainingFormat.source(i.longestRecentRunSource))
        i.recentResult?.let { r ->
            InputRow("Recent result", "${TrainingFormat.distance(r.distanceMeters, units)} in ${TrainingFormat.clock(r.durationSeconds)}", "You entered this")
        }
        i.vo2max?.let { v ->
            InputRow("Fitness (VO₂max)", "$v", "Calculated from your result" + (i.paceMethod?.let { " ($it)" } ?: ""))
        }
        if (i.zonePacesSecondsPerKm.isNotEmpty()) {
            InputRow(
                "Training paces",
                i.zonePacesSecondsPerKm.entries.sortedBy { it.key }.joinToString("\n") { (zone, pace) -> "Zone $zone: ${TrainingFormat.pace(pace, units)}" },
                "Calculated from your result",
            )
        } else {
            InputRow("Training paces", "None", "Workouts use heart-rate zones. Add a recent result to get paces.")
        }
        InputRow("Max heart rate", i.maxHr?.let { "$it bpm" } ?: "Not set", if (i.maxHr != null) "From your profile" else "Set it in Profile for heart-rate targets")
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
            listOfNotNull(week.index?.let { "Week ${it + 1}" }, week.phase?.let { TrainingFormat.phase(it) }).joinToString(" · "),
            style = MaterialTheme.typography.titleSmall,
        )
        val volume = buildString {
            append(TrainingFormat.range(week.startsOn, end))
            val planned = listOfNotNull(TrainingFormat.volumeTime(week.planned), TrainingFormat.volumeDistance(week.planned, units))
            if (planned.isNotEmpty()) append(" · about ${planned.joinToString(", ")}")
            if (status != PlanStatus.DRAFT && week.startsOn <= today) {
                TrainingFormat.volumeTime(week.actual)?.let { append(" · done $it") }
            }
        }
        Text(volume, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val runs = week.workouts.size
        if (runsAsked != null && runs < runsAsked && week.workouts.none { it.role == WorkoutRole.RACE }) {
            Text(
                "$runs runs, not $runsAsked: a week too short for all of them leaves out easy runs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            week.workouts.forEach { w ->
                val row: @Composable () -> Unit = {
                    Row(Modifier.padding(vertical = 6.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            TrainingFormat.shortDayName(w.scheduledOn.dayOfWeek),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(40.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(w.definition.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(workoutLine(w, units), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    DetailPage(title = "Your plans", onBack = onBack, refreshing = s.loading && s.plans.isNotEmpty(), onRefresh = vm::load) {
        s.message?.let { item(key = "message") { MessageBanner(it, isError = true) } }
        when {
            s.plans.isEmpty() && s.loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            s.plans.isEmpty() -> item(key = "empty") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = "No plans yet",
                    message = "Create a plan for a race or for general fitness.",
                    action = { FitPrimaryButton(text = "Create a plan", onClick = onNewPlan) },
                )
            }
            else -> {
                // A draft can be made while another plan runs; approving it asks to stop that one first.
                item(key = "new") { FitSecondaryButton(text = "Create a plan", onClick = onNewPlan, icon = FitIcons.Plus) }
                items(s.plans, key = { it.id }) { p ->
                    FitCard(onClick = { onOpenPlan(p.id) }) {
                        Text(TrainingFormat.planTitle(p.goal), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${TrainingFormat.planStatus(p.status)} · ${TrainingFormat.range(p.startDate, p.endDate)}",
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

    DetailPage(title = "New plan", subtitle = "Built as a draft you review", onBack = onBack) {
        s.message?.let { item(key = "message") { MessageBanner(it, isError = true) } }
        item(key = "goal") {
            Field("Goal", s.errors["goal"]) {
                Chips(TrainingGoal.entries, s.goal, TrainingFormat::goal) { g -> vm.update { it.copy(goal = g) } }
            }
        }
        if (TrainingFormat.isRace(s.goal)) {
            item(key = "race") {
                Field("Race day", s.errors["raceDate"]) {
                    OutlinedButton(onClick = { dialog = FormDialog.RACE_DATE }) {
                        Text(s.raceDate?.let { TrainingFormat.date(it, today.year) } ?: "Choose the date")
                    }
                }
            }
            item(key = "target") {
                FitTextField(
                    value = s.targetTime,
                    onValueChange = { v -> vm.update { it.copy(targetTime = v) } },
                    label = "Target time (optional)",
                    placeholder = if (s.goal == TrainingGoal.FIVE_K) "24:30" else "1:45:00",
                    error = s.errors["targetTimeSeconds"],
                )
            }
        } else {
            item(key = "weeks") {
                FitTextField(
                    value = s.weeks,
                    onValueChange = { v -> vm.update { it.copy(weeks = v.filter(Char::isDigit).take(2)) } },
                    label = "Weeks",
                    keyboardType = KeyboardType.Number,
                    error = s.errors["weeks"],
                )
            }
        }
        item(key = "start") {
            Field("Starts", s.errors["startDate"]) {
                OutlinedButton(onClick = { dialog = FormDialog.START_DATE }) {
                    Text(s.startDate?.let { TrainingFormat.date(it, today.year) } ?: "Today")
                }
            }
        }
        item(key = "runs") {
            Field("Runs a week", s.errors["runDaysPerWeek"]) {
                Chips((3..6).toList(), s.runDaysPerWeek, { "$it" }) { n -> vm.update { it.copy(runDaysPerWeek = n) } }
            }
        }
        item(key = "long") {
            Field("Long run day", s.errors["longRunDay"]) {
                Chips((1..7).toList(), s.longRunDay, { TrainingFormat.dayName(it).take(3) }) { d -> vm.update { it.copy(longRunDay = d) } }
            }
        }
        item(key = "rest") {
            Field(
                "Rest days",
                s.errors["restDays"],
                hint = if (s.restDays == null) "From your profile" else null,
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(selected = d in s.shownRestDays, onClick = { vm.toggleRestDay(d) }, label = { Text(TrainingFormat.dayName(d).take(3)) })
                    }
                }
            }
        }
        item(key = "now-header") {
            Column {
                SectionHeader("Your running now (optional)")
                Text(
                    "Leave these empty to measure them from your runs of the last 4 weeks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "weekly") {
            FitTextField(
                value = s.weeklyMinutes,
                onValueChange = { v -> vm.update { it.copy(weeklyMinutes = v.filter(Char::isDigit).take(4)) } },
                label = "Running a week",
                suffix = "min",
                keyboardType = KeyboardType.Number,
                error = s.errors["currentWeeklySeconds"],
            )
        }
        item(key = "longest") {
            FitTextField(
                value = s.longestMinutes,
                onValueChange = { v -> vm.update { it.copy(longestMinutes = v.filter(Char::isDigit).take(3)) } },
                label = "Longest recent run",
                suffix = "min",
                keyboardType = KeyboardType.Number,
                error = s.errors["longestRecentRunSeconds"],
            )
        }
        item(key = "result") {
            Field(
                "Recent race or time trial (optional)",
                s.errors["recentResult"],
                hint = "Used to work out your training paces.",
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = s.resultDistance == null, onClick = { vm.update { it.copy(resultDistance = null) } }, label = { Text("None") })
                    ResultDistance.entries.forEach { d ->
                        FilterChip(selected = s.resultDistance == d, onClick = { vm.update { it.copy(resultDistance = d) } }, label = { Text(d.label) })
                    }
                }
            }
        }
        if (s.resultDistance != null) {
            item(key = "result-time") {
                FitTextField(
                    value = s.resultTime,
                    onValueChange = { v -> vm.update { it.copy(resultTime = v) } },
                    label = "Your time",
                    placeholder = "24:30",
                    error = s.errors["recentResult"],
                )
            }
        }
        item(key = "submit") {
            FitPrimaryButton(
                text = "Create draft",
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
internal fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}
