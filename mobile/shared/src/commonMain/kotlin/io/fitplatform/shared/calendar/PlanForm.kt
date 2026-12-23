package io.fitplatform.shared.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanLengthReason
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.DayPicker
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitStepper
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.PickField
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TileGrid
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.designsystem.part
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_back
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_close
import io.fitplatform.shared.resources.count_months
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.date_today
import io.fitplatform.shared.resources.editor_fewer
import io.fitplatform.shared.resources.editor_more
import io.fitplatform.shared.resources.goal_first_5k
import io.fitplatform.shared.resources.paces_from_runs
import io.fitplatform.shared.resources.pick_day
import io.fitplatform.shared.resources.pick_day_use
import io.fitplatform.shared.resources.pick_no_target
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.plan_a_race
import io.fitplatform.shared.resources.plan_a_week
import io.fitplatform.shared.resources.plan_create_draft
import io.fitplatform.shared.resources.plan_first_day
import io.fitplatform.shared.resources.plan_first_days
import io.fitplatform.shared.resources.plan_goal_first_text
import io.fitplatform.shared.resources.plan_goal_fitter
import io.fitplatform.shared.resources.plan_goal_fitter_text
import io.fitplatform.shared.resources.plan_how_many_weeks
import io.fitplatform.shared.resources.plan_length_target
import io.fitplatform.shared.resources.plan_length_too_far
import io.fitplatform.shared.resources.plan_length_unknown
import io.fitplatform.shared.resources.plan_length_usual
import io.fitplatform.shared.resources.plan_length_volume
import io.fitplatform.shared.resources.plan_long_run_day
import io.fitplatform.shared.resources.plan_longest_is
import io.fitplatform.shared.resources.plan_longest_recent_run
import io.fitplatform.shared.resources.plan_measure_it
import io.fitplatform.shared.resources.plan_measured_from_runs
import io.fitplatform.shared.resources.plan_new
import io.fitplatform.shared.resources.plan_next
import io.fitplatform.shared.resources.plan_no_target
import io.fitplatform.shared.resources.plan_pace_easy
import io.fitplatform.shared.resources.plan_pace_easy_text
import io.fitplatform.shared.resources.plan_pace_for
import io.fitplatform.shared.resources.plan_pace_intervals
import io.fitplatform.shared.resources.plan_pace_intervals_text
import io.fitplatform.shared.resources.plan_pace_tempo
import io.fitplatform.shared.resources.plan_pace_tempo_text
import io.fitplatform.shared.resources.plan_paces_heart_rate
import io.fitplatform.shared.resources.plan_paces_hr_note
import io.fitplatform.shared.resources.plan_paces_mine
import io.fitplatform.shared.resources.plan_paces_note
import io.fitplatform.shared.resources.plan_q_goal
import io.fitplatform.shared.resources.plan_q_now
import io.fitplatform.shared.resources.plan_q_paces
import io.fitplatform.shared.resources.plan_q_race
import io.fitplatform.shared.resources.plan_q_start
import io.fitplatform.shared.resources.plan_q_week
import io.fitplatform.shared.resources.plan_q_weeks
import io.fitplatform.shared.resources.plan_race_day
import io.fitplatform.shared.resources.plan_rest_days
import io.fitplatform.shared.resources.plan_running_a_week
import io.fitplatform.shared.resources.plan_runs_a_week
import io.fitplatform.shared.resources.plan_see_first
import io.fitplatform.shared.resources.plan_step_of
import io.fitplatform.shared.resources.plan_strength_a_week
import io.fitplatform.shared.resources.plan_summary
import io.fitplatform.shared.resources.plan_summary_aiming
import io.fitplatform.shared.resources.plan_summary_long_run
import io.fitplatform.shared.resources.plan_summary_runs
import io.fitplatform.shared.resources.plan_summary_weeks
import io.fitplatform.shared.resources.plan_target_time
import io.fitplatform.shared.resources.plan_you_entered_this
import io.fitplatform.shared.resources.plan_your_paces
import io.fitplatform.shared.resources.unit_hours_short
import io.fitplatform.shared.resources.unit_minutes_short
import io.fitplatform.shared.resources.unit_seconds_short
import io.fitplatform.shared.resources.wheel_hours
import io.fitplatform.shared.resources.wheel_minutes
import io.fitplatform.shared.resources.wheel_seconds
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PlanChoice { RACE_DAY, START_DAY, TARGET, WEEKLY, LONGEST }

/**
 * A new plan, one question at a time: what for, when, your week, your paces and how much you run now. Every answer
 * is picked, most of them already filled in. A [goal] picked on Plan is answered already. The server builds it as a draft, which you see before anything is added.
 */
@Composable
fun PlanDraftScreen(goal: TrainingGoal?, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val vm = koinViewModel<PlanDraftViewModel>()
    LaunchedEffect(Unit) { goal?.let(vm::startWith) }
    val s by vm.state.collectAsStateWithLifecycle()
    var choice by remember { mutableStateOf<PlanChoice?>(null) }
    var pace by remember { mutableStateOf<PaceKind?>(null) }
    val today = remember { ServerClock.todayIn(TimeZone.currentSystemDefault()) }
    val errors = s.errors.mapValues { (_, v) -> v.resolve() }
    val race = TrainingFormat.isRace(s.goal)

    LaunchedEffect(s.createdPlanId) {
        s.createdPlanId?.let {
            vm.opened()
            onCreated(it)
        }
    }

    FitPage(
        sky = true,
        top = {
            val along by animateFloatAsState((s.step.ordinal + 1f) / (s.steps.size + 1), tween(700), label = "along")
            SkyTop(hills = goalHills(s.goal), room = 150.dp, lines = GoalLine, dots = listOf(SkyDot(along, 8.dp, FitColors.Accent), GoalFlag)) {
                StepBar(s.step, s.steps)
                AnimatedContent(s.step, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(120)) }, label = "question") { step ->
                    Text(stringResource(question(step, s.goal)), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                }
            }
        },
        bar = {
            RoundButton(FitIcons.Close, stringResource(Res.string.action_close), onBack, Modifier.testTag(TestTags.BACK))
            PageTitle(stringResource(Res.string.plan_new))
        },
    ) {
        s.message?.let { part(key = "message") { MessageBanner(it.resolve(), Modifier.padding(bottom = 12.dp), isError = true) } }
        part(key = "step") {
            AnimatedContent(
                s.step,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    (slideInHorizontally(tween(280)) { w -> if (forward) w / 3 else -w / 3 } + fadeIn(tween(280)))
                        .togetherWith(slideOutHorizontally(tween(200)) { w -> if (forward) -w / 3 else w / 3 } + fadeOut(tween(160)))
                        .using(SizeTransform(clip = false))
                },
                label = "step",
            ) { step ->
                Column(Modifier.fillMaxWidth()) {
                    when (step) {
                        PlanStep.GOAL -> GoalStep(s, vm, errors)
                        PlanStep.WHEN -> WhenStep(s, vm, today, errors) { choice = it }
                        PlanStep.WEEK -> WeekStep(s, vm, errors)
                        PlanStep.PACES -> PacesStep(s, vm, errors) { pace = it }
                        PlanStep.NOW -> NowStep(s, today, errors, { choice = it }, vm::goTo)
                    }
                }
            }
        }
        part(key = "buttons", top = 26.dp) {
            val last = s.step == s.steps.last()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.step != PlanStep.entries.first()) FitSecondaryButton(stringResource(Res.string.action_back), { vm.back() }, enabled = !s.submitting)
                FitPrimaryButton(
                    stringResource(if (last) Res.string.plan_create_draft else Res.string.plan_next), vm::next,
                    Modifier.weight(1f).testTag(if (last) TestTags.CREATE_DRAFT else TestTags.PLAN_NEXT), loading = s.submitting,
                )
            }
            if (last) SmallNote(stringResource(Res.string.plan_see_first), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
        }
    }

    when (choice) {
        null -> Unit
        PlanChoice.RACE_DAY -> DaySheet(
            title = stringResource(Res.string.plan_race_day),
            initial = s.raceDate ?: s.suggestedRaceDay(today),
            today = today,
            min = today,
            max = today.plus(DatePeriod(days = 365 + 51 * 7)),
            confirm = { stringResource(Res.string.pick_day_use, Dates.dayMonthLong(it, today.year).resolve()) },
            onPick = { d -> vm.update { it.copy(raceDate = d, errors = it.errors - "raceDate") } },
            onDismiss = { choice = null },
        )
        PlanChoice.START_DAY -> DaySheet(
            title = stringResource(Res.string.plan_first_day),
            initial = s.startDate ?: today,
            today = today,
            min = today,
            max = today.plus(DatePeriod(days = 365)),
            confirm = { if (it == today) stringResource(Res.string.pick_day_use, stringResource(Res.string.date_today)) else stringResource(Res.string.pick_day_use, Dates.dayMonthLong(it, today.year).resolve()) },
            onPick = { d -> vm.update { it.copy(startDate = d.takeIf { it != today }) } },
            onDismiss = { choice = null },
        )
        PlanChoice.TARGET -> TargetTimeSheet(s, { seconds -> vm.update { it.copy(targetTime = seconds?.let(TrainingFormat::clock).orEmpty(), errors = it.errors - "targetTimeSeconds") } }) { choice = null }
        PlanChoice.WEEKLY -> MinutesSheet(
            stringResource(Res.string.plan_running_a_week), s.weeklyMinutes.toIntOrNull() ?: 180, 24,
            { minutes -> vm.update { it.copy(weeklyMinutes = minutes?.toString().orEmpty()) } },
        ) { choice = null }
        PlanChoice.LONGEST -> MinutesSheet(
            stringResource(Res.string.plan_longest_recent_run), s.longestMinutes.toIntOrNull() ?: 60, 8,
            { minutes -> vm.update { it.copy(longestMinutes = minutes?.toString().orEmpty()) } },
        ) { choice = null }
    }
    pace?.let { kind -> PaceSheet(kind, s, { vm.setPace(kind, it) }) { pace = null } }
}

private fun question(step: PlanStep, goal: TrainingGoal): StringResource = when (step) {
    PlanStep.GOAL -> Res.string.plan_q_goal
    PlanStep.WHEN -> if (goal.isRace) Res.string.plan_q_race else if (goal == TrainingGoal.FIRST_FIVE_K) Res.string.plan_q_start else Res.string.plan_q_weeks
    PlanStep.WEEK -> Res.string.plan_q_week
    PlanStep.PACES -> Res.string.plan_q_paces
    PlanStep.NOW -> Res.string.plan_q_now
}

/** How far along the builder is: a short bar for each question, orange up to this one. */
@Composable
private fun StepBar(step: PlanStep, steps: List<PlanStep>) {
    val words = stringResource(Res.string.plan_step_of, step.ordinal + 1, steps.size)
    Row(Modifier.fillMaxWidth().semantics { contentDescription = words }.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEach { each ->
            val color by animateColorAsState(if (each.ordinal <= step.ordinal) FitColors.Accent else FitColors.Field, tween(320), label = "step-bar")
            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun GoalStep(s: PlanFormState, vm: PlanDraftViewModel, errors: Map<String, String>) {
    GoalTiles(s.goal, s.units, vm::pickGoal)
    errors["goal"]?.let { FieldError(it) }
}

/** What a plan can be for: a race, or just to get fitter. */
@Composable
internal fun GoalTiles(picked: TrainingGoal, units: UnitSystem, onPick: (TrainingGoal) -> Unit) {
    GoalTile(
        stringResource(Res.string.goal_first_5k), stringResource(Res.string.plan_goal_first_text), picked == TrainingGoal.FIRST_FIVE_K,
        Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag(TestTags.planGoal(TrainingGoal.FIRST_FIVE_K.name)),
    ) { onPick(TrainingGoal.FIRST_FIVE_K) }
    TileGrid(
        TrainingGoal.entries.filter { it.isRace }.map { goal ->
            { m: Modifier ->
                val meters = TrainingFormat.raceMeters(goal) ?: 0
                val note = if (meters > 10_000) ActivityFormat.distanceRound(meters.toDouble(), units)?.resolve().orEmpty() else stringResource(Res.string.plan_a_race)
                GoalTile(TrainingFormat.goal(goal).resolve(), note, picked == goal, m.testTag(TestTags.planGoal(goal.name))) { onPick(goal) }
            }
        },
    )
    GoalTile(
        stringResource(Res.string.plan_goal_fitter), stringResource(Res.string.plan_goal_fitter_text), picked == TrainingGoal.GENERAL_FITNESS,
        Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.planGoal(TrainingGoal.GENERAL_FITNESS.name)),
    ) { onPick(TrainingGoal.GENERAL_FITNESS) }
}

@Composable
private fun WhenStep(s: PlanFormState, vm: PlanDraftViewModel, today: LocalDate, errors: Map<String, String>, open: (PlanChoice) -> Unit) {
    if (TrainingFormat.isRace(s.goal)) {
        PickField(
            stringResource(Res.string.plan_target_time), s.targetTime.ifBlank { stringResource(Res.string.plan_no_target) },
            { open(PlanChoice.TARGET) }, error = errors["targetTimeSeconds"], container = FitColors.Top, unset = s.targetTime.isBlank(),
        )
        PickField(
            stringResource(Res.string.plan_race_day),
            s.raceDate?.let { Dates.fullDate(it, today.year).resolve() } ?: stringResource(Res.string.pick_day),
            { open(PlanChoice.RACE_DAY) }, Modifier.padding(top = 10.dp), icon = FitIcons.Calendar, error = errors["raceDate"], container = FitColors.Top, unset = s.raceDate == null,
        )
        s.length?.let { SmallNote(lengthWords(it, s.targetTime), Modifier.padding(top = 8.dp, start = 4.dp, bottom = 2.dp)) }
    } else if (s.goal == TrainingGoal.GENERAL_FITNESS) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.plan_how_many_weeks), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            FitStepper(
                s.weeks.toIntOrNull() ?: 12, PlanFormState.WEEKS, { n -> vm.update { it.copy(weeks = n.toString()) } },
                lessLabel = stringResource(Res.string.editor_fewer), moreLabel = stringResource(Res.string.editor_more), container = FitColors.Raised,
            )
        }
        errors["weeks"]?.let { FieldError(it) }
    }
    PickField(
        stringResource(Res.string.plan_first_day),
        s.startDate?.let { Dates.fullDate(it, today.year).resolve() } ?: stringResource(Res.string.date_today),
        { open(PlanChoice.START_DAY) }, Modifier.padding(top = 10.dp), icon = FitIcons.Calendar, error = errors["startDate"], container = FitColors.Top,
    )
}

/** "By your recent runs, 1:30:00 takes about 8 months." */
@Composable
private fun lengthWords(length: PlanLengthDto, target: String): String {
    val months = (length.weeks / 4.35).roundToInt()
    val time = if (length.weeks <= 16) pluralStringResource(Res.plurals.count_weeks, length.weeks, length.weeks) else pluralStringResource(Res.plurals.count_months, months, months)
    return when (length.reason) {
        PlanLengthReason.USUAL -> stringResource(Res.string.plan_length_usual, time)
        PlanLengthReason.VOLUME -> stringResource(Res.string.plan_length_volume, time)
        PlanLengthReason.TARGET -> stringResource(Res.string.plan_length_target, target, time)
        PlanLengthReason.TOO_FAR -> stringResource(Res.string.plan_length_too_far, target)
        PlanLengthReason.UNKNOWN_LEVEL -> stringResource(Res.string.plan_length_unknown)
    }
}

@Composable
private fun WeekStep(s: PlanFormState, vm: PlanDraftViewModel, errors: Map<String, String>) {
    val names = (1..7).map { TrainingFormat.dayName(it).resolve() }
    val initials = names.map { it.take(1) }
    if (s.goal == TrainingGoal.FIRST_FIVE_K) {
        Label(stringResource(Res.string.plan_rest_days))
        DayPicker(initials, names, s.shownRestDays, vm::toggleRestDay)
        errors["restDays"]?.let { FieldError(it) }
        SmallNote(stringResource(Res.string.plan_first_days), Modifier.padding(top = 14.dp))
        return
    }
    Label(stringResource(Res.string.plan_runs_a_week))
    FitSegments((3..6).map { it to "$it" }, s.runDaysPerWeek, { n -> vm.update { it.copy(runDaysPerWeek = n) } }, container = FitColors.Top)
    errors["runDaysPerWeek"]?.let { FieldError(it) }
    Label(stringResource(Res.string.plan_rest_days), Modifier.padding(top = 18.dp))
    DayPicker(initials, names, s.shownRestDays, vm::toggleRestDay)
    errors["restDays"]?.let { FieldError(it) }
    Label(stringResource(Res.string.plan_long_run_day), Modifier.padding(top = 18.dp))
    DayPicker(initials, names, setOf(s.longRunDay), { d -> vm.update { it.copy(longRunDay = d) } }, single = true)
    errors["longRunDay"]?.let { FieldError(it) }
    Label(stringResource(Res.string.plan_strength_a_week), Modifier.padding(top = 18.dp))
    StrengthPicker(s.strengthPerWeek) { n -> vm.update { it.copy(strengthPerWeek = n) } }
}

/** Your heart rate zones, or three paces: the ones your recent runs show, to change on wheels. */
@Composable
private fun PacesStep(s: PlanFormState, vm: PlanDraftViewModel, errors: Map<String, String>, open: (PaceKind) -> Unit) {
    FitSegments(
        listOf(false to stringResource(Res.string.plan_paces_heart_rate), true to stringResource(Res.string.plan_paces_mine)),
        s.pacesOn, vm::usePaces, Modifier.testTag(TestTags.PLAN_PACES_ON), container = FitColors.Top,
    )
    AnimatedVisibility(s.pacesOn, enter = expandVertically(tween(260)) + fadeIn(tween(260)), exit = shrinkVertically(tween(200)) + fadeOut(tween(160))) {
        val unit = WorkoutWords.paceUnit(Sport.RUNNING, s.units).resolve()
        RowsCard(
            PaceKind.entries.map { kind ->
                {
                    FitRow(
                        stringResource(paceName(kind)), Modifier.testTag(TestTags.planPace(kind.name)),
                        remark = stringResource(paceUse(kind)), value = "${WorkoutDrafts.paceText(s.pace(kind), s.units)} $unit", onClick = { open(kind) },
                    )
                }
            },
            Modifier.padding(top = 14.dp),
        )
    }
    errors["paces"]?.let { FieldError(it) }
    errors["recentResult"]?.let { FieldError(it) }
    if (!s.pacesOn && s.zones.isNotEmpty()) ZonesCard(s.zones, Modifier.padding(top = 14.dp))
    val note = when {
        !s.pacesOn -> Res.string.plan_paces_hr_note
        s.pacesFromRuns -> Res.string.paces_from_runs
        else -> Res.string.plan_paces_note
    }
    SmallNote(stringResource(note), Modifier.padding(top = 12.dp))
}

private fun paceName(kind: PaceKind) = when (kind) {
    PaceKind.EASY -> Res.string.plan_pace_easy
    PaceKind.TEMPO -> Res.string.plan_pace_tempo
    PaceKind.INTERVALS -> Res.string.plan_pace_intervals
}

private fun paceUse(kind: PaceKind) = when (kind) {
    PaceKind.EASY -> Res.string.plan_pace_easy_text
    PaceKind.TEMPO -> Res.string.plan_pace_tempo_text
    PaceKind.INTERVALS -> Res.string.plan_pace_intervals_text
}

/** How much you run now, then the whole plan in three rows, each leading back to its question. */
@Composable
private fun NowStep(s: PlanFormState, today: LocalDate, errors: Map<String, String>, open: (PlanChoice) -> Unit, goTo: (PlanStep) -> Unit) {
    val measured = stringResource(Res.string.plan_measured_from_runs)
    val entered = stringResource(Res.string.plan_you_entered_this)
    val weekly = s.weeklyMinutes.toIntOrNull()
    val longest = s.longestMinutes.toIntOrNull()
    RowsCard(
        listOf(
            {
                FitRow(
                    weekly?.let { stringResource(Res.string.plan_a_week, TrainingFormat.hoursMinutes(it * 60).resolve()) } ?: stringResource(Res.string.plan_running_a_week),
                    remark = if (weekly != null) entered else measured, onClick = { open(PlanChoice.WEEKLY) },
                )
            },
            {
                FitRow(
                    longest?.let { stringResource(Res.string.plan_longest_is, TrainingFormat.hoursMinutes(it * 60).resolve()) } ?: stringResource(Res.string.plan_longest_recent_run),
                    remark = if (longest != null) entered else measured, onClick = { open(PlanChoice.LONGEST) },
                )
            },
        ),
    )
    listOf("currentWeeklySeconds", "longestRecentRunSeconds").forEach { f -> errors[f]?.let { FieldError(it) } }

    SectionTitle(stringResource(Res.string.plan_summary), Modifier.padding(top = 24.dp))
    val race = TrainingFormat.isRace(s.goal)
    val day = s.raceDate?.let { Dates.fullDate(it, today.year).resolve() }
    val whenWords = when {
        !race -> stringResource(Res.string.plan_summary_weeks, s.weeks.toIntOrNull() ?: 12)
        day != null && s.targetTime.isNotBlank() -> stringResource(Res.string.plan_summary_aiming, day, s.targetTime)
        else -> day.orEmpty()
    }
    val unit = WorkoutWords.paceUnit(Sport.RUNNING, s.units).resolve()
    val paces = if (s.pacesOn) PaceKind.entries.joinToString(" · ") { WorkoutDrafts.paceText(s.pace(it), s.units) } + " $unit" else stringResource(Res.string.plan_paces_heart_rate)
    RowsCard(
        listOf(
            { FitRow(TrainingFormat.goal(s.goal).resolve(), remark = whenWords, onClick = { goTo(PlanStep.WHEN) }) },
            {
                FitRow(
                    stringResource(Res.string.plan_summary_runs, s.runDaysPerWeek),
                    remark = stringResource(Res.string.plan_summary_long_run, TrainingFormat.dayName(s.longRunDay).resolve()), onClick = { goTo(PlanStep.WEEK) },
                )
            },
            { FitRow(stringResource(Res.string.plan_your_paces), remark = paces, onClick = { goTo(PlanStep.PACES) }) },
        ),
    )
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 4.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)

@Composable
internal fun GoalTile(title: String, note: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color by animateColorAsState(if (selected) FitColors.White else FitColors.Raised, tween(220), label = "goal")
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            this.selected = selected
            role = Role.RadioButton
        },
        shape = MaterialTheme.shapes.large,
        color = color,
        contentColor = if (selected) FitColors.OnAccent else FitColors.White,
    ) {
        Column(Modifier.heightIn(min = 80.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(note, style = MaterialTheme.typography.bodyMedium, color = if (selected) FitColors.Bar else FitColors.Muted)
        }
    }
}

/** A finish time on wheels. It starts at Garmin's own time for the race, where you copied it: nothing is predicted here. */
@Composable
private fun TargetTimeSheet(s: PlanFormState, onUse: (Int?) -> Unit, onDismiss: () -> Unit) {
    val meters = TrainingFormat.raceMeters(s.goal) ?: return
    val garmin = s.garminTimes.entries.firstOrNull { abs(it.key - meters) < 60 }?.value
    var seconds by remember { mutableIntStateOf(TrainingFormat.parseTime(s.targetTime) ?: garmin ?: (meters * 360 / 1000 / 300 * 300)) }
    // A time from Garmin needn't be a multiple of five seconds: it then gets its own place on the wheel.
    val start = remember { seconds }
    val clock = TrainingFormat.clock(seconds)
    FitSheet(
        title = clock,
        subtitle = stringResource(
            Res.string.plan_pace_for,
            WorkoutDrafts.paceText((seconds * 1000L / meters).toInt(), s.units), WorkoutWords.paceUnit(Sport.RUNNING, s.units).resolve(), TrainingFormat.goal(s.goal).resolve(),
        ),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, clock), { sheet.close { onUse(seconds) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = seconds > 0)
            FitSecondaryButton(stringResource(Res.string.pick_no_target), { sheet.close { onUse(null) } }, container = FitColors.Field)
        },
    ) {
        TimeWheels(seconds, { seconds = it }, exact = start)
    }
}

/** One of your paces on wheels, in minutes and seconds a kilometre (or a mile). */
@Composable
private fun PaceSheet(kind: PaceKind, s: PlanFormState, onUse: (Int) -> Unit, onDismiss: () -> Unit) {
    val per = paceMeters(Sport.RUNNING, s.units)
    var pace by remember { mutableIntStateOf((s.pace(kind) * per / 1000 / 5).roundToInt() * 5) }
    val perKm = (pace * 1000 / per).roundToInt()
    val text = WorkoutDrafts.paceText(perKm, s.units)
    FitSheet(
        title = "$text ${WorkoutWords.paceUnit(Sport.RUNNING, s.units).resolve()}",
        subtitle = stringResource(paceUse(kind)),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, text), { sheet.close { onUse(perKm) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE))
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        val minutes = remember { (2..15).toList() }
        val seconds = remember { (0..55 step 5).toList() }
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.wheel_minutes), minutes.map { "$it" }, minutes.indexOf(pace / 60).coerceAtLeast(0), stringResource(Res.string.unit_minutes_short), 56.dp) {
                    pace = minutes[it] * 60 + pace % 60
                },
                WheelColumn(stringResource(Res.string.wheel_seconds), seconds.map { it.toString().padStart(2, '0') }, seconds.indexOf(pace % 60).coerceAtLeast(0), stringResource(Res.string.unit_seconds_short), 56.dp) {
                    pace = pace / 60 * 60 + seconds[it]
                },
            ),
        )
    }
}

/** Hours and minutes, or back to measuring it from your runs. */
@Composable
private fun MinutesSheet(title: String, initial: Int, maxHours: Int, onUse: (Int?) -> Unit, onDismiss: () -> Unit) {
    var total by remember { mutableIntStateOf(initial) }
    val words: UiText = TrainingFormat.hoursMinutes(total * 60)
    FitSheet(
        title = title,
        subtitle = words.resolve(),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, words.resolve()), { sheet.close { onUse(total) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE))
            FitSecondaryButton(stringResource(Res.string.plan_measure_it), { sheet.close { onUse(null) } }, container = FitColors.Field)
        },
    ) {
        val hours = remember { (0..maxHours).toList() }
        val minutes = remember { wheelValues(0..55, 5, initial % 60) }
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.wheel_hours), hours.map { "$it" }, (total / 60).coerceAtMost(maxHours), stringResource(Res.string.unit_hours_short)) { total = hours[it] * 60 + total % 60 },
                WheelColumn(stringResource(Res.string.wheel_minutes), minutes.map { it.toString().padStart(2, '0') }, minutes.indexOf(total % 60).coerceAtLeast(0), stringResource(Res.string.unit_minutes_short)) {
                    total = total / 60 * 60 + minutes[it]
                },
            ),
        )
    }
}
