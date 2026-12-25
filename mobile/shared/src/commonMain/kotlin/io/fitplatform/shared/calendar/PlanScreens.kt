package io.fitplatform.shared.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.DayState
import io.fitplatform.designsystem.DayStateMark
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.smoothThrough
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlanWeek
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_about
import io.fitplatform.shared.resources.calendar_plan_until
import io.fitplatform.shared.resources.calendar_this_week
import io.fitplatform.shared.resources.calendar_weeks
import io.fitplatform.shared.resources.calendar_your_plans
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.days_to_go
import io.fitplatform.shared.resources.garmin_send
import io.fitplatform.shared.resources.plan_approve
import io.fitplatform.shared.resources.plan_built_from
import io.fitplatform.shared.resources.plan_calculated_from_result
import io.fitplatform.shared.resources.plan_calculated_from_result_method
import io.fitplatform.shared.resources.plan_careful
import io.fitplatform.shared.resources.plan_change
import io.fitplatform.shared.resources.plan_change_text
import io.fitplatform.shared.resources.plan_chart
import io.fitplatform.shared.resources.plan_chart_now
import io.fitplatform.shared.resources.plan_delete
import io.fitplatform.shared.resources.plan_delete_text
import io.fitplatform.shared.resources.plan_delete_title
import io.fitplatform.shared.resources.plan_discard
import io.fitplatform.shared.resources.plan_discard_draft
import io.fitplatform.shared.resources.plan_discard_text
import io.fitplatform.shared.resources.plan_discard_title
import io.fitplatform.shared.resources.plan_draft_line
import io.fitplatform.shared.resources.plan_draft_passed
import io.fitplatform.shared.resources.plan_draft_text
import io.fitplatform.shared.resources.plan_effort
import io.fitplatform.shared.resources.plan_finished_on
import io.fitplatform.shared.resources.plan_history
import io.fitplatform.shared.resources.plan_history_empty
import io.fitplatform.shared.resources.plan_history_empty_text
import io.fitplatform.shared.resources.plan_most_time
import io.fitplatform.shared.resources.plan_no_hills
import io.fitplatform.shared.resources.plan_pace_easy
import io.fitplatform.shared.resources.plan_pace_intervals
import io.fitplatform.shared.resources.plan_pace_tempo
import io.fitplatform.shared.resources.plan_paces_you_picked
import io.fitplatform.shared.resources.plan_from
import io.fitplatform.shared.resources.plan_from_your_profile
import io.fitplatform.shared.resources.plan_hide_week
import io.fitplatform.shared.resources.plan_long_run
import io.fitplatform.shared.resources.plan_longest_recent_run
import io.fitplatform.shared.resources.plan_max_hr
import io.fitplatform.shared.resources.plan_new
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
import io.fitplatform.shared.resources.plan_race_on
import io.fitplatform.shared.resources.plan_race_pace_small
import io.fitplatform.shared.resources.plan_recent_result
import io.fitplatform.shared.resources.plan_removed
import io.fitplatform.shared.resources.plan_removed_text
import io.fitplatform.shared.resources.plan_rest_days
import io.fitplatform.shared.resources.plan_result_value
import io.fitplatform.shared.resources.plan_resume
import io.fitplatform.shared.resources.plan_resume_fitness
import io.fitplatform.shared.resources.plan_resume_race
import io.fitplatform.shared.resources.plan_running_a_week_now
import io.fitplatform.shared.resources.plan_runs_a_week
import io.fitplatform.shared.resources.plan_set_max_hr
import io.fitplatform.shared.resources.plan_show_all
import io.fitplatform.shared.resources.plan_show_fewer
import io.fitplatform.shared.resources.plan_show_week
import io.fitplatform.shared.resources.plan_stop
import io.fitplatform.shared.resources.plan_stop_text
import io.fitplatform.shared.resources.plan_stop_title
import io.fitplatform.shared.resources.plan_strength_a_week
import io.fitplatform.shared.resources.plan_strength_note
import io.fitplatform.shared.resources.plan_target_small
import io.fitplatform.shared.resources.plan_title
import io.fitplatform.shared.resources.plan_week_fewer_runs
import io.fitplatform.shared.resources.plan_week_n
import io.fitplatform.shared.resources.plan_week_of
import io.fitplatform.shared.resources.plan_weeks_from
import io.fitplatform.shared.resources.plan_weeks_small
import io.fitplatform.shared.resources.plan_why
import io.fitplatform.shared.resources.plan_you_entered_this
import io.fitplatform.shared.resources.plan_your_paces
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.resources.week_row_of
import io.fitplatform.shared.resources.workout_steps_of
import io.fitplatform.shared.resources.zone_1
import io.fitplatform.shared.resources.zone_2
import io.fitplatform.shared.resources.zone_3
import io.fitplatform.shared.resources.zone_4
import io.fitplatform.shared.resources.zone_5
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.ui.rememberGoing
import io.fitplatform.shared.uiText
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.domain.inYourLanguage
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** How many weeks a plan's page shows before "Show all". */
private const val WEEKS_SHOWN = 4

/** One plan: its weeks as bars, what is asked of each, and what it was built from. A draft is approved or discarded here. */
@Composable
fun PlanScreen(id: String, onBack: () -> Unit, onOpenWorkout: (String) -> Unit, onOpenRace: () -> Unit = {}, onSetUpWatch: () -> Unit = {}) {
    val vm = koinViewModel<PlanViewModel> { parametersOf(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val sending = koinViewModel<GarminSendingViewModel>()
    val garmin by sending.state.collectAsStateWithLifecycle()
    var stopping by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var all by rememberSaveable { mutableStateOf(false) }
    // The weeks opened to see their workouts, by their Monday.
    var opened by rememberSaveable { mutableStateOf(listOf<String>()) }
    val plan = s.plan

    LaunchedEffect(s.gone) { if (s.gone && discarding) onBack() }

    if (s.building && plan != null) {
        PlanBuilding(plan, s.today, s.units, vm::built)
        return
    }

    val title = plan?.let { TrainingFormat.planTitle(it.summary.goal, it.summary.focus).resolve() } ?: stringResource(Res.string.plan_title)
    FitPage(
        sky = true,
        top = { PlanTop(plan.takeIf { !s.gone }, title, s.today) },
        bar = {
            BackButton(onBack)
            if (plan != null && plan.summary.status != PlanStatus.ACTIVE) {
                Spacer(Modifier.weight(1f))
                Text(TrainingFormat.planStatus(plan.summary.status).resolve(), Modifier.padding(end = 10.dp), style = MaterialTheme.typography.titleMedium, color = FitColors.OnSky)
            }
        },
        refreshing = s.loading && plan != null,
        onRefresh = vm::load,
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        garmin.error?.let { messagePart(UiText.Plain(it), true, sending::dismissError, key = "garmin-error") }
        when {
            s.gone -> part(key = "gone") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.plan_removed),
                    message = stringResource(Res.string.plan_removed_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_back), onClick = onBack) },
                )
            }
            plan == null && s.loading -> loadingPart()
            plan == null -> part(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.plan_not_loaded),
                    message = stringResource(Res.string.plan_not_loaded_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::load) },
                )
            }
            else -> {
                part(key = "title", top = 14.dp) { PlanNumbers(plan, s.today, s.units) }
                if (plan.summary.raceAhead(s.today)) {
                    part(key = "race", top = 18.dp) {
                        RowsCard(listOf({ FitRow(stringResource(Res.string.plan_race_day), Modifier.testTag(TestTags.OPEN_RACE), onClick = onOpenRace, icon = FitIcons.Mountain) }))
                    }
                }
                part(key = "actions", top = 18.dp) { PlanDecision(plan.summary, s.busy, s.today, vm::approve, vm::resume) { stopping = true } }
                val sent = garmin.sent(plan.summary.id)
                if (garmin.canSetUp && plan.summary.status == PlanStatus.ACTIVE) {
                    part(key = "watch", top = 4.dp) {
                        RowsCard(listOf({ FitRow(stringResource(Res.string.garmin_send), Modifier.testTag(TestTags.WATCH_SET_UP), onClick = onSetUpWatch, icon = FitIcons.Watch) }))
                    }
                }
                if (garmin.connected && (sent || plan.summary.status == PlanStatus.ACTIVE)) {
                    part(key = "garmin", top = 4.dp) {
                        if (sent) {
                            SentToGarmin(garmin, { sending.plan(id, false) }, onSetUpWatch, plan = true)
                        } else {
                            FitPrimaryButton(stringResource(Res.string.garmin_send), { sending.plan(id, true) }, Modifier.fillMaxWidth().testTag(TestTags.GARMIN_SEND), loading = garmin.busy)
                        }
                    }
                }
                if (plan.warnings.isNotEmpty()) {
                    part(key = "warnings", top = 12.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { plan.warnings.forEach { MessageBanner(it.message.inYourLanguage()) } }
                    }
                }
                // A first 5K has the same sessions for everyone: no strength, no paces, nothing measured.
                val first = plan.summary.goal == TrainingGoal.FIRST_FIVE_K
                if (!first) part(key = "why", top = 24.dp) { HowBuilt(plan) }
                if (!first && plan.summary.status == PlanStatus.ACTIVE) {
                    part(key = "change", top = 12.dp) {
                        RowsCard(
                            listOf({
                                FitRow(
                                    stringResource(Res.string.plan_change), Modifier.testTag(TestTags.PLAN_CHANGE), remark = stringResource(Res.string.plan_change_text),
                                    onClick = { changing = true }, icon = FitIcons.Edit, enabled = !s.busy,
                                )
                            }),
                        )
                    }
                }
                if (!first && (plan.summary.status == PlanStatus.ACTIVE || plan.summary.status == PlanStatus.DRAFT)) {
                    part(key = "strength", top = 24.dp) { StrengthDays(s.strengthAsked ?: plan.inputs.strengthPerWeek, plan.summary.goal.isRace, vm::setStrength) }
                }
                weeksParts(plan, s, all, { all = !all }, opened, { key -> opened = if (key in opened) opened - key else opened + key }, onOpenWorkout)
                if (!first) {
                    part(key = "inputs", top = 28.dp) { BuiltFrom(plan, s.units) }
                    part(key = "paces", top = 28.dp) { Paces(plan, s.units) }
                }
                if (plan.summary.status == PlanStatus.ACTIVE || plan.summary.status == PlanStatus.PAUSED) {
                    part(key = "end", top = 24.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (plan.summary.status == PlanStatus.ACTIVE) {
                                FitSecondaryButton(stringResource(Res.string.plan_pause), vm::pause, Modifier.weight(1f), enabled = !s.busy)
                            }
                            FitSecondaryButton(stringResource(Res.string.plan_stop), { stopping = true }, Modifier.weight(1f), enabled = !s.busy)
                        }
                    }
                }
                if (plan.summary.status.over) {
                    part(key = "delete", top = 24.dp) {
                        FitSecondaryButton(stringResource(Res.string.plan_delete), { deleting = true }, Modifier.fillMaxWidth(), icon = FitIcons.Trash, enabled = !s.busy)
                    }
                }
            }
        }
    }

    if (deleting) {
        DeletePlanDialog({ discarding = true; vm.delete() }) { deleting = false }
    }
    if (changing && plan != null) ChangePlanSheet(plan, vm::reshape) { changing = false }
    if (stopping && plan != null) {
        val draft = plan.summary.status == PlanStatus.DRAFT
        ConfirmDialog(
            title = stringResource(if (draft) Res.string.plan_discard_title else Res.string.plan_stop_title),
            text = stringResource(if (draft) Res.string.plan_discard_text else Res.string.plan_stop_text),
            confirm = stringResource(if (draft) Res.string.plan_discard else Res.string.plan_stop),
            onConfirm = {
                discarding = draft
                vm.stop()
            },
            onDismiss = { stopping = false },
        )
    }
}

/** Why the plan is as it is, and what it comes to: where you are now, how far it goes and which runs are hard. */
@Composable
private fun HowBuilt(plan: Plan) {
    SectionTitle(stringResource(Res.string.plan_why))
    Text(planWhy(plan).resolve(), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge)
    val facts = remember(plan) { planFacts(plan) }
    if (facts.isNotEmpty()) RowsCard(facts.map { (label, value) -> { FitRow(stringResource(label), remark = value.resolve()) } })
}

/** How often a week strength goes beside the runs; picking another number plans it anew from today. */
@Composable
private fun StrengthDays(perWeek: Int, race: Boolean, onPick: (Int) -> Unit) {
    SectionTitle(stringResource(Res.string.plan_strength_a_week))
    StrengthPicker(perWeek, onPick)
    if (perWeek > 0 && race) SmallNote(stringResource(Res.string.plan_strength_note), Modifier.padding(top = 10.dp))
}

@Composable
internal fun StrengthPicker(perWeek: Int, onPick: (Int) -> Unit) = FitSegments(
    listOf(0 to stringResource(Res.string.plan_none), 1 to "1", 2 to "2"), perWeek, onPick, container = FitColors.Top, tag = { TestTags.planStrength(it) },
)

/** Where a plan's phases begin: index of the first week to the phase. A recovery week is part of the phase it is in. */
internal fun phaseStarts(phases: List<TrainingPhase?>): List<Pair<Int, TrainingPhase>> {
    var last: TrainingPhase? = null
    return phases.mapIndexedNotNull { i, p ->
        if (p == null || p == last || (p == TrainingPhase.RECOVERY && last != null)) null else (i to p).also { last = p }
    }
}

/** The plan as the range ahead: as high each week as it asks for running, orange as far as it has come. */
@Composable
private fun PlanTop(plan: Plan?, title: String, today: LocalDate) {
    if (plan == null || plan.weeks.size < 2) {
        SkyTop { if (plan != null) SkyTitle(title, planLine(plan.summary, today)) }
        return
    }
    val weeks = plan.weeks
    val now = if (plan.summary.status != PlanStatus.DRAFT) weeks.indexOfFirst { it.startsOn == TrainingFormat.monday(today) } else -1
    val count = pluralStringResource(Res.plurals.count_weeks, weeks.size, weeks.size)
    val description = if (now >= 0) stringResource(Res.string.plan_chart_now, count, now + 1) else stringResource(Res.string.plan_chart, count)
    val hills = remember(plan) { planHills(weeks.map { it.planned.seconds }) }
    // Today's place in the week too, so it moves on every day.
    val at = (now + (today.dayOfWeek.ordinal + 0.5f) / 7) / weeks.size
    SkyTop(
        hills = hills, room = 200.dp,
        lines = remember(now, plan) { if (now >= 0) listOf(SkyLine(TrailColor, dotted = true), SkyLine(FitColors.Accent, to = at)) else listOf(SkyLine(TrailColor, dotted = true)) },
        dots = remember(now, plan) { if (now >= 0) listOf(SkyDot(at, 8.dp, FitColors.Accent, pulse = true)) else emptyList() },
        gone = if (now >= 0) rememberGoing(at) else null,
        ground = {
            val starts = phaseStarts(weeks.map { it.phase })
            val current = starts.lastOrNull { it.first <= now }?.takeIf { now >= 0 }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp).padding(horizontal = 10.dp).padding(bottom = 4.dp)
                    .clearAndSetSemantics { contentDescription = description },
                contentAlignment = Alignment.BottomCenter,
            ) { PhaseNames(starts, weeks.size, starts.indexOf(current)) }
        },
    ) { SkyTitle(title, planLine(plan.summary, today)) }
}

/** The weeks' running as hills, the biggest one the summit. */
internal fun planHills(seconds: List<Int>, foot: Float = 42f, tall: Float = 86f, lift: Float = 80f): SkyHills {
    val most = seconds.max().coerceAtLeast(1)
    val heights = seconds.map { foot + tall * it / most }
    val half = 0.5f / heights.size
    return SkyHills.behind({ x, w -> smoothThrough(heights, (x / w - half) / (1 - 2 * half)) }, lift = lift)
}

/** "Race on 18 April, 117 days to go". */
@Composable
private fun planLine(p: PlanSummary, today: LocalDate): String {
    val race = p.raceDate
    val toGo = race?.let { today.daysUntil(it) } ?: 0
    val line = (if (race != null) uiText(Res.string.plan_race_on, Dates.dayMonthLong(race, today.year)) else Dates.longRange(p.startDate, p.endDate, today.year)).resolve()
    val days = if (toGo > 0 && p.status != PlanStatus.ABANDONED) pluralStringResource(Res.plurals.days_to_go, toGo, toGo) else null
    return listOfNotNull(line, days).joinToString(", ")
}

/** The phases' names, each where its first week is. One without room is left out, this week's and the last one first to stay. */
@Composable
private fun PhaseNames(starts: List<Pair<Int, TrainingPhase>>, weeks: Int, current: Int) {
    Layout(
        content = {
            starts.forEachIndexed { i, (_, phase) ->
                Text(TrainingFormat.phase(phase).resolve(), style = MaterialTheme.typography.labelMedium, color = if (i == current) FitColors.Accent else FitColors.Muted, maxLines = 1, softWrap = false)
            }
        },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val width = constraints.maxWidth
        val at = placeables.mapIndexed { i, p -> (starts[i].first * width / weeks).coerceAtMost(width - p.width).coerceAtLeast(0) }
        val order = (listOf(current, placeables.lastIndex) + placeables.indices).filter { it in placeables.indices }.distinct()
        val kept = mutableListOf<Int>()
        val gap = 8.dp.roundToPx()
        order.forEach { i -> if (kept.none { k -> at[i] < at[k] + placeables[k].width + gap && at[k] < at[i] + placeables[i].width + gap }) kept += i }
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) { kept.forEach { placeables[it].place(at[it], 0) } }
    }
}

@Composable
private fun PlanNumbers(plan: Plan, today: LocalDate, units: UnitSystem) {
    val p = plan.summary
    val (n, of) = planWeek(p, TrainingFormat.monday(today))
    val started = p.status != PlanStatus.DRAFT && n in 1..of
    StatGrid(
        listOfNotNull(
            p.targetTimeSeconds?.let { StatValue(TrainingFormat.clock(it), stringResource(Res.string.plan_target_small)) },
            p.goalPaceSecondsPerKm?.let { StatValue(WorkoutDrafts.paceText(it, units), stringResource(Res.string.plan_race_pace_small)) },
            StatValue(if (started) stringResource(Res.string.workout_steps_of, n, of) else "$of", stringResource(Res.string.plan_weeks_small)),
        ),
    )
}

/** What a draft or a paused plan waits for. */
@Composable
private fun PlanDecision(plan: PlanSummary, busy: Boolean, today: LocalDate, onApprove: () -> Unit, onResume: () -> Unit, onDiscard: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (plan.status) {
            PlanStatus.DRAFT -> {
                if (plan.startDate < today) {
                    MessageBanner(stringResource(Res.string.plan_draft_passed, TrainingFormat.date(plan.startDate).resolve()))
                } else {
                    Text(stringResource(Res.string.plan_draft_text), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                    FitPrimaryButton(stringResource(Res.string.plan_approve), onApprove, Modifier.fillMaxWidth().testTag(TestTags.APPROVE_PLAN), loading = busy)
                }
                FitSecondaryButton(stringResource(Res.string.plan_discard_draft), onDiscard, Modifier.fillMaxWidth(), enabled = !busy)
            }
            PlanStatus.PAUSED -> {
                val since = plan.pausedOn?.let { stringResource(Res.string.plan_paused_since, TrainingFormat.date(it).resolve()) } ?: stringResource(Res.string.plan_paused_recently)
                val then = stringResource(if (!plan.goal.isRace) Res.string.plan_resume_fitness else Res.string.plan_resume_race)
                Text("$since $then", style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                FitPrimaryButton(stringResource(Res.string.plan_resume), onResume, Modifier.fillMaxWidth(), loading = busy)
            }
            PlanStatus.ACTIVE, PlanStatus.COMPLETED, PlanStatus.ABANDONED -> Unit
        }
    }
}

private fun LazyListScope.weeksParts(
    plan: Plan,
    s: PlanUiState,
    all: Boolean,
    onAll: () -> Unit,
    opened: List<String>,
    onOpen: (String) -> Unit,
    onOpenWorkout: (String) -> Unit,
) {
    if (plan.weeks.isEmpty()) return
    val draft = plan.summary.status == PlanStatus.DRAFT
    // A plan under way starts at this week; a draft, or one that is over, at its beginning.
    val first = plan.weeks.indexOfFirst { it.startsOn == TrainingFormat.monday(s.today) }.takeIf { it >= 0 && !draft }?.coerceAtMost(maxOf(0, plan.weeks.size - WEEKS_SHOWN)) ?: 0
    val shown = if (all || plan.weeks.size <= WEEKS_SHOWN + 1) plan.weeks else plan.weeks.drop(first).take(WEEKS_SHOWN)
    part(key = "weeks", top = 24.dp) {
        SectionTitle(stringResource(Res.string.calendar_weeks))
        RowsCard(
            shown.map { week ->
                {
                    val key = week.startsOn.toString()
                    // A draft is exactly as generated, so a whole week with fewer runs than asked for is the
                    // generator leaving out easy runs; later, it may be the user's own deletes.
                    val whole = week.startsOn >= plan.summary.startDate && week.startsOn.plus(DatePeriod(days = 6)) <= plan.summary.endDate
                    WeekRow(week, plan.summary.startDate, draft, s.today, s.units, plan.inputs.runDaysPerWeek.takeIf { draft && whole }, key in opened, { onOpen(key) }, onOpenWorkout)
                }
            },
        )
        if (plan.weeks.size > WEEKS_SHOWN + 1) {
            FitSecondaryButton(
                if (all) stringResource(Res.string.plan_show_fewer) else stringResource(Res.string.plan_show_all, plan.weeks.size),
                onAll, Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

/** "Week 4, build", its volume, and once opened its workouts. */
@Composable
private fun WeekRow(
    week: PlanWeek,
    planStart: LocalDate,
    draft: Boolean,
    today: LocalDate,
    units: UnitSystem,
    runsAsked: Int?,
    open: Boolean,
    onOpen: () -> Unit,
    onOpenWorkout: (String) -> Unit,
) {
    val monday = TrainingFormat.monday(today)
    val thisWeek = !draft && week.startsOn == monday
    val name = listOfNotNull(week.index?.let { uiText(Res.string.plan_week_n, it + 1) }, week.phase?.let { TrainingFormat.phase(it) }).joinedBy(", ")
    val from = if (thisWeek) uiText(Res.string.calendar_this_week) else uiText(Res.string.plan_from, Dates.dayMonthLong(maxOf(week.startsOn, planStart)))
    val planned = volumeWords(week.planned, units)
    val value = when {
        draft || week.startsOn > monday -> planned?.let { uiText(Res.string.calendar_about, it) }
        planned == null -> volumeWords(week.actual, units)
        week.planned.meters > 0 && (week.actual.meters > 0 || week.actual.complete) -> uiText(Res.string.week_row_of, weekNumber(week.actual.meters.toDouble(), units), planned)
        else -> TrainingFormat.volumeTime(week.actual)
    }
    val action = stringResource(if (open) Res.string.plan_hide_week else Res.string.plan_show_week)
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = action, role = Role.Button, onClick = onOpen).heightIn(min = 64.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(name.resolve(), style = MaterialTheme.typography.titleMedium)
                Text(from.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
            value?.let { Text(it.resolve(), style = MaterialTheme.typography.titleMedium) }
            Icon(if (open) FitIcons.ChevronUp else FitIcons.ChevronDown, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
        if (open) {
            val runs = week.workouts.count { !it.isStrength }
            if (runsAsked != null && runs < runsAsked && week.workouts.none { it.role == WorkoutRole.RACE }) {
                SmallNote(stringResource(Res.string.plan_week_fewer_runs, runs, runsAsked), Modifier.padding(bottom = 6.dp))
            }
            // A draft's workouts aren't on the calendar yet: nothing to open.
            week.workouts.forEach { w -> PlanWorkoutRow(w, today, units, if (draft) null else ({ onOpenWorkout(w.id) })) }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun PlanWorkoutRow(w: PlannedWorkout, today: LocalDate, units: UnitSystem, onClick: (() -> Unit)?) {
    val state = TrainingFormat.state(w, today)
    val label = TrainingFormat.stateLabel(state).resolve()
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick).semantics { stateDescription = label } else Modifier.semantics(mergeDescendants = true) { })
            .heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(TrainingFormat.shortDayName(w.scheduledOn.dayOfWeek).resolve(), Modifier.width(40.dp), style = MaterialTheme.typography.labelMedium, color = FitColors.Muted)
        Column(Modifier.weight(1f)) {
            Text(w.title.resolve(), style = MaterialTheme.typography.titleSmall)
            Text(workoutLine(w, units).resolve(), style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
        }
        if (onClick != null) {
            DayStateMark(
                when (state) {
                    WorkoutState.DONE -> DayState.DONE
                    WorkoutState.PLANNED -> if (w.scheduledOn == today) DayState.TODAY else DayState.PLANNED
                    WorkoutState.MISSED -> DayState.MISSED
                    WorkoutState.SKIPPED -> DayState.SKIPPED
                },
                size = 24.dp,
            )
        }
    }
}

/** What the plan was built from, each with where it came from: entered, the profile, or measured from runs. */
@Composable
private fun BuiltFrom(plan: Plan, units: UnitSystem) {
    val i = plan.inputs
    SectionTitle(stringResource(Res.string.plan_built_from))
    RowsCard(
        buildList<@Composable () -> Unit> {
            add { FitRow(stringResource(Res.string.plan_runs_a_week), value = "${i.runDaysPerWeek}") }
            add {
                FitRow(
                    stringResource(Res.string.plan_rest_days), remark = TrainingFormat.source(i.restDaysSource).resolve(),
                    value = i.restDays.map { TrainingFormat.shortDayName(it).resolve() }.joinToString(", ").ifEmpty { stringResource(Res.string.plan_none) },
                )
            }
            add { FitRow(stringResource(Res.string.plan_long_run), value = TrainingFormat.dayName(i.longRunDay).resolve()) }
            i.wishes.maxRunSeconds?.let { most -> add { FitRow(stringResource(Res.string.plan_most_time), value = TrainingFormat.hoursMinutes(most).resolve()) } }
            if (i.wishes.effort != PlanEffort.BALANCED || i.wishes.hurts) {
                add { FitRow(stringResource(Res.string.plan_effort), value = stringResource(if (i.wishes.hurts) Res.string.plan_careful else effortName(i.wishes.effort))) }
            }
            if (!i.wishes.hills) add { FitRow(stringResource(Res.string.plan_no_hills)) }
            add {
                FitRow(
                    stringResource(Res.string.plan_running_a_week_now), remark = TrainingFormat.source(i.currentWeeklySource).resolve(),
                    value = TrainingFormat.hoursMinutes(i.currentWeeklySeconds).resolve(),
                )
            }
            add {
                FitRow(
                    stringResource(Res.string.plan_longest_recent_run), remark = TrainingFormat.source(i.longestRecentRunSource).resolve(),
                    value = TrainingFormat.hoursMinutes(i.longestRecentRunSeconds).resolve(),
                )
            }
            i.recentResult?.let { r ->
                add {
                    FitRow(
                        stringResource(Res.string.plan_recent_result), remark = stringResource(Res.string.plan_you_entered_this),
                        value = stringResource(Res.string.plan_result_value, TrainingFormat.distance(r.distanceMeters, units).resolve(), TrainingFormat.clock(r.durationSeconds)),
                    )
                }
            }
            add {
                FitRow(
                    stringResource(Res.string.plan_max_hr),
                    remark = stringResource(if (i.maxHr != null) Res.string.plan_from_your_profile else Res.string.plan_set_max_hr),
                    value = i.maxHr?.let { stringResource(Res.string.value_bpm, "$it") } ?: stringResource(Res.string.plan_not_set),
                )
            }
        },
    )
}

@Composable
private fun Paces(plan: Plan, units: UnitSystem) {
    val i = plan.inputs
    val picked = i.paces
    val has = picked != null || (i.zonePacesSecondsPerKm.isNotEmpty() && i.paceMethod != RunningZonesDto.METHOD)
    SectionTitle(stringResource(Res.string.plan_your_paces), remark = if (has) WorkoutWords.paceUnit(Sport.RUNNING, units).resolve() else null)
    if (picked != null) {
        StatGrid(
            listOf(
                StatValue(WorkoutDrafts.paceText(picked.easySecondsPerKm, units), stringResource(Res.string.plan_pace_easy)),
                StatValue(WorkoutDrafts.paceText(picked.tempoSecondsPerKm, units), stringResource(Res.string.plan_pace_tempo)),
                StatValue(WorkoutDrafts.paceText(picked.intervalSecondsPerKm, units), stringResource(Res.string.plan_pace_intervals)),
            ),
        )
        SmallNote(stringResource(Res.string.plan_paces_you_picked), Modifier.padding(top = 12.dp))
        return
    }
    // By heart rate; older plans have paces worked out from a result.
    if (!has) {
        SmallNote(stringResource(Res.string.plan_no_paces))
        return
    }
    val words = listOf(Res.string.zone_1, Res.string.zone_2, Res.string.zone_3, Res.string.zone_4, Res.string.zone_5)
    StatGrid(
        i.zonePacesSecondsPerKm.entries.sortedBy { it.key }.map { (zone, pace) ->
            StatValue(WorkoutDrafts.paceText(pace, units), words.getOrNull(zone - 1)?.let { stringResource(it) } ?: "$zone")
        },
    )
    SmallNote(i.paceMethod?.let { stringResource(Res.string.plan_calculated_from_result_method, it) } ?: stringResource(Res.string.plan_calculated_from_result), Modifier.padding(top = 12.dp))
}

@Composable
private fun DeletePlanDialog(onDelete: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    title = stringResource(Res.string.plan_delete_title),
    text = stringResource(Res.string.plan_delete_text),
    confirm = stringResource(Res.string.plan_delete),
    onConfirm = onDelete,
    onDismiss = onDismiss,
)

/** Plans that are over, newest first, each to look back at or delete. */
@Composable
fun PlanHistoryScreen(onBack: () -> Unit, onOpenPlan: (String) -> Unit) {
    val vm = koinViewModel<PlansViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<String?>(null) }
    LifecycleResumeEffect(Unit) {
        vm.load()
        onPauseOrDispose { }
    }
    val today = remember { ServerClock.todayIn(TimeZone.currentSystemDefault()) }
    FitPage(
        sky = true,
        top = { SkyTop(room = 72.dp) },
        bar = {
            BackButton(onBack)
            PageTitle(stringResource(Res.string.plan_history))
        },
        refreshing = s.loading && s.past.isNotEmpty(),
        onRefresh = vm::load,
    ) {
        s.message?.let { part(key = "message") { MessageBanner(it.resolve(), Modifier.padding(bottom = 12.dp), isError = true) } }
        when {
            s.past.isEmpty() && s.loading -> loadingPart()
            s.past.isEmpty() && s.message != null -> part(key = "again") {
                FitSecondaryButton(stringResource(Res.string.action_try_again), vm::load, Modifier.fillMaxWidth())
            }
            s.past.isEmpty() -> part(key = "empty") {
                EmptyState(FitIcons.Calendar, stringResource(Res.string.plan_history_empty), stringResource(Res.string.plan_history_empty_text))
            }
            else -> s.past.forEach { p ->
                part(key = p.id) { PlanSummaryCard(p, today, onDelete = { deleting = p.id }) { onOpenPlan(p.id) } }
            }
        }
    }
    deleting?.let { id -> DeletePlanDialog({ vm.delete(id) }) { deleting = null } }
}

/** The plan under way and drafts; those that are over have a page of their own. */
@Composable
fun PlansScreen(onBack: () -> Unit, onOpenPlan: (String) -> Unit, onNewPlan: () -> Unit, onHistory: () -> Unit) {
    val vm = koinViewModel<PlansViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.load()
        onPauseOrDispose { }
    }
    val today = remember { ServerClock.todayIn(TimeZone.currentSystemDefault()) }
    FitPage(
        sky = true,
        top = { SkyTop(room = 72.dp) },
        bar = {
            BackButton(onBack)
            PageTitle(stringResource(Res.string.calendar_your_plans))
        },
        refreshing = s.loading && s.plans.isNotEmpty(),
        onRefresh = vm::load,
    ) {
        s.message?.let { part(key = "message") { MessageBanner(it.resolve(), Modifier.padding(bottom = 12.dp), isError = true) } }
        when {
            s.plans.isEmpty() && s.loading -> loadingPart()
            s.plans.isEmpty() && s.message != null -> part(key = "again") {
                FitSecondaryButton(stringResource(Res.string.action_try_again), vm::load, Modifier.fillMaxWidth())
            }
            s.open.isEmpty() -> part(key = "empty") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.plan_no_plans),
                    message = stringResource(Res.string.plan_no_plans_text),
                    action = { FitPrimaryButton(text = stringResource(Res.string.plan_new), onClick = onNewPlan, icon = FitIcons.Plus) },
                )
            }
            else -> {
                s.open.forEach { p -> part(key = p.id) { PlanSummaryCard(p, today) { onOpenPlan(p.id) } } }
                // A draft can be made while another plan runs; approving it asks to stop that one first.
                part(key = "new", top = 8.dp) { FitSecondaryButton(stringResource(Res.string.plan_new), onNewPlan, Modifier.fillMaxWidth(), icon = FitIcons.Plus) }
            }
        }
        if (s.past.isNotEmpty()) {
            part(key = "history", top = 16.dp) {
                RowsCard(listOf({ FitRow(stringResource(Res.string.plan_history), value = "${s.past.size}", onClick = onHistory) }))
            }
        }
    }
}

@Composable
private fun PlanSummaryCard(p: PlanSummary, today: LocalDate, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    val (n, of) = planWeek(p, TrainingFormat.monday(today))
    val weeks = pluralStringResource(Res.plurals.count_weeks, of, of)
    val line: UiText = when (p.status) {
        PlanStatus.DRAFT -> uiText(Res.string.plan_draft_line, UiText.Plain(weeks), Dates.dayMonthLong(p.startDate, today.year))
        PlanStatus.ACTIVE, PlanStatus.PAUSED -> listOfNotNull(
            p.raceDate?.let { uiText(Res.string.plan_race_on, Dates.dayMonthLong(it, today.year)) } ?: uiText(Res.string.calendar_plan_until, Dates.dayMonthLong(p.endDate, today.year)),
            uiText(Res.string.plan_week_of, n, of).takeIf { n in 1..of },
        ).joinedBy(", ")
        PlanStatus.COMPLETED -> listOf(uiText(Res.string.plan_finished_on, Dates.dayMonthLong(p.endDate, today.year)), UiText.Plain(weeks)).joinedBy(", ")
        // When it was stopped isn't kept, only what it was meant to be.
        PlanStatus.ABANDONED -> uiText(Res.string.plan_weeks_from, UiText.Plain(weeks), Dates.dayMonthLong(p.startDate, today.year))
    }
    FitCard(Modifier.padding(bottom = 10.dp), onClick = onClick, padding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(TrainingFormat.planTitle(p.goal, p.focus).resolve(), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.headlineSmall)
            Text(
                TrainingFormat.planStatus(p.status).resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleSmall,
                color = if (p.status == PlanStatus.ACTIVE) FitColors.Accent else FitColors.Muted,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(line.resolve(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            if (onDelete != null) RoundButton(FitIcons.Trash, stringResource(Res.string.plan_delete), onDelete, container = FitColors.Raised)
        }
        val share = when (p.status) {
            PlanStatus.ACTIVE, PlanStatus.PAUSED -> ((n - 1).coerceAtLeast(0).toFloat() / of).coerceIn(0f, 1f)
            PlanStatus.COMPLETED -> 1f
            PlanStatus.DRAFT, PlanStatus.ABANDONED -> null
        }
        if (share != null) FitBar(share, Modifier.padding(top = 14.dp), color = if (p.status == PlanStatus.ACTIVE) FitColors.Accent else FitColors.Done)
    }
}
