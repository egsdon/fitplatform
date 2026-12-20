package io.fitplatform.shared.calendar

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.DayPicker
import io.fitplatform.designsystem.DayState
import io.fitplatform.designsystem.DayStateMark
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
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.PickField
import io.fitplatform.designsystem.PickTile
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TileGrid
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_close
import io.fitplatform.shared.resources.editor_fewer
import io.fitplatform.shared.resources.editor_more
import io.fitplatform.shared.resources.move_to_today
import io.fitplatform.shared.resources.pick_day
import io.fitplatform.shared.resources.pick_day_use
import io.fitplatform.shared.resources.pick_no_target
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.plan_a_race
import io.fitplatform.shared.resources.plan_a_week
import io.fitplatform.shared.resources.plan_another_time
import io.fitplatform.shared.resources.plan_another_time_text
import io.fitplatform.shared.resources.plan_create_draft
import io.fitplatform.shared.resources.plan_goal_fitter
import io.fitplatform.shared.resources.plan_goal_fitter_text
import io.fitplatform.shared.resources.plan_how_many_weeks
import io.fitplatform.shared.resources.plan_how_much_now
import io.fitplatform.shared.resources.plan_idea_big
import io.fitplatform.shared.resources.plan_idea_bit
import io.fitplatform.shared.resources.plan_idea_faster
import io.fitplatform.shared.resources.plan_idea_now
import io.fitplatform.shared.resources.plan_long_run_day
import io.fitplatform.shared.resources.plan_longest_is
import io.fitplatform.shared.resources.plan_longest_recent_run
import io.fitplatform.shared.resources.plan_measure_it
import io.fitplatform.shared.resources.plan_measured_from_runs
import io.fitplatform.shared.resources.plan_new
import io.fitplatform.shared.resources.plan_no_result
import io.fitplatform.shared.resources.plan_no_result_text
import io.fitplatform.shared.resources.plan_no_target
import io.fitplatform.shared.resources.plan_pace_for
import io.fitplatform.shared.resources.plan_race_day
import io.fitplatform.shared.resources.plan_rest_days
import io.fitplatform.shared.resources.plan_result_value
import io.fitplatform.shared.resources.plan_running_a_week
import io.fitplatform.shared.resources.plan_runs_a_week
import io.fitplatform.shared.resources.plan_see_first
import io.fitplatform.shared.resources.plan_set_paces_from
import io.fitplatform.shared.resources.plan_starts_on
import io.fitplatform.shared.resources.plan_starts_today
import io.fitplatform.shared.resources.plan_target_time
import io.fitplatform.shared.resources.plan_you_entered_this
import io.fitplatform.shared.resources.plan_your_records
import io.fitplatform.shared.resources.unit_hours_short
import io.fitplatform.shared.resources.unit_minutes_short
import io.fitplatform.shared.resources.wheel_hours
import io.fitplatform.shared.resources.wheel_minutes
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

private enum class PlanChoice { RACE_DAY, START_DAY, TARGET, RESULT, WEEKLY, LONGEST }

/** A new plan: every answer picked, most of them already filled in from what is known. The server builds it as a draft. */
@Composable
fun PlanDraftScreen(onBack: () -> Unit, onCreated: (String) -> Unit) {
    val vm = koinViewModel<PlanDraftViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var choice by remember { mutableStateOf<PlanChoice?>(null) }
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
    val errors = s.errors.mapValues { (_, v) -> v.resolve() }
    val race = TrainingFormat.isRace(s.goal)

    LaunchedEffect(s.createdPlanId) {
        s.createdPlanId?.let {
            vm.opened()
            onCreated(it)
        }
    }

    FitPage(
        top = {
            Column(
                Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = pageTopPadding() + 4.dp, bottom = PanelOverlap + 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TileGrid(
                    TrainingGoal.entries.filter { it != TrainingGoal.GENERAL_FITNESS }.map { goal ->
                        { m: Modifier ->
                            val meters = TrainingFormat.raceMeters(goal) ?: 0
                            val note = if (meters > 10_000) ActivityFormat.distanceRound(meters.toDouble(), s.units)?.resolve().orEmpty() else stringResource(Res.string.plan_a_race)
                            GoalTile(TrainingFormat.goal(goal).resolve(), note, s.goal == goal, m) { vm.update { it.copy(goal = goal, targetTime = if (goal == it.goal) it.targetTime else "") } }
                        }
                    },
                )
                GoalTile(stringResource(Res.string.plan_goal_fitter), stringResource(Res.string.plan_goal_fitter_text), s.goal == TrainingGoal.GENERAL_FITNESS, Modifier.fillMaxWidth()) {
                    vm.update { it.copy(goal = TrainingGoal.GENERAL_FITNESS) }
                }
            }
        },
        bar = {
            RoundButton(FitIcons.Close, stringResource(Res.string.action_close), onBack, Modifier.testTag(TestTags.BACK))
            PageTitle(stringResource(Res.string.plan_new))
        },
    ) {
        s.message?.let { part(key = "message") { MessageBanner(it.resolve(), Modifier.padding(bottom = 12.dp), isError = true) } }
        errors["goal"]?.let { part(key = "goal") { FieldError(it) } }
        part(key = "when") {
            if (race) {
                PickField(
                    stringResource(Res.string.plan_race_day),
                    s.raceDate?.let { Dates.fullDate(it, today.year).resolve() } ?: stringResource(Res.string.pick_day),
                    { choice = PlanChoice.RACE_DAY }, icon = FitIcons.Calendar, error = errors["raceDate"], container = FitColors.Top, unset = s.raceDate == null,
                )
                PickField(
                    stringResource(Res.string.plan_target_time), s.targetTime.ifBlank { stringResource(Res.string.plan_no_target) },
                    { choice = PlanChoice.TARGET }, Modifier.padding(top = 10.dp), error = errors["targetTimeSeconds"], container = FitColors.Top, unset = s.targetTime.isBlank(),
                )
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.plan_how_many_weeks), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    FitStepper(
                        s.weeks.toIntOrNull() ?: 12, PlanFormState.WEEKS, { n -> vm.update { it.copy(weeks = n.toString()) } },
                        lessLabel = stringResource(Res.string.editor_fewer), moreLabel = stringResource(Res.string.editor_more), container = FitColors.Raised,
                    )
                }
                errors["weeks"]?.let { FieldError(it) }
            }
        }
        part(key = "days", top = 18.dp) {
            val names = (1..7).map { TrainingFormat.dayName(it).resolve() }
            val initials = names.map { it.take(1) }
            Label(stringResource(Res.string.plan_runs_a_week))
            FitSegments((3..6).map { it to "$it" }, s.runDaysPerWeek, { n -> vm.update { it.copy(runDaysPerWeek = n) } }, container = FitColors.Top)
            errors["runDaysPerWeek"]?.let { FieldError(it) }
            Label(stringResource(Res.string.plan_rest_days), Modifier.padding(top = 18.dp))
            DayPicker(initials, names, s.shownRestDays, vm::toggleRestDay)
            errors["restDays"]?.let { FieldError(it) }
            Label(stringResource(Res.string.plan_long_run_day), Modifier.padding(top = 18.dp))
            DayPicker(initials, names, setOf(s.longRunDay), { d -> vm.update { it.copy(longRunDay = d) } }, single = true)
            errors["longRunDay"]?.let { FieldError(it) }
        }
        part(key = "result", top = 28.dp) { ResultRows(s, vm) { choice = PlanChoice.RESULT } }
        part(key = "now", top = 28.dp) {
            SectionTitle(stringResource(Res.string.plan_how_much_now))
            val measured = stringResource(Res.string.plan_measured_from_runs)
            val entered = stringResource(Res.string.plan_you_entered_this)
            val weekly = s.weeklyMinutes.toIntOrNull()
            val longest = s.longestMinutes.toIntOrNull()
            RowsCard(
                listOf(
                    {
                        FitRow(
                            weekly?.let { stringResource(Res.string.plan_a_week, TrainingFormat.hoursMinutes(it * 60).resolve()) } ?: stringResource(Res.string.plan_running_a_week),
                            remark = if (weekly != null) entered else measured, onClick = { choice = PlanChoice.WEEKLY },
                        )
                    },
                    {
                        FitRow(
                            longest?.let { stringResource(Res.string.plan_longest_is, TrainingFormat.hoursMinutes(it * 60).resolve()) } ?: stringResource(Res.string.plan_longest_recent_run),
                            remark = if (longest != null) entered else measured, onClick = { choice = PlanChoice.LONGEST },
                        )
                    },
                    {
                        FitRow(
                            s.startDate?.let { stringResource(Res.string.plan_starts_on, Dates.fullDate(it, today.year).resolve()) } ?: stringResource(Res.string.plan_starts_today),
                            onClick = { choice = PlanChoice.START_DAY },
                        )
                    },
                ),
            )
            listOf("currentWeeklySeconds", "longestRecentRunSeconds", "startDate").forEach { f -> errors[f]?.let { FieldError(it) } }
        }
        part(key = "submit", top = 24.dp) {
            FitPrimaryButton(stringResource(Res.string.plan_create_draft), vm::submit, Modifier.fillMaxWidth().testTag(TestTags.CREATE_DRAFT), loading = s.submitting)
            SmallNote(stringResource(Res.string.plan_see_first), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
        }
    }

    when (choice) {
        null -> Unit
        PlanChoice.RACE_DAY -> DaySheet(
            title = stringResource(Res.string.plan_race_day),
            initial = s.raceDate ?: today.plus(DatePeriod(days = 84)),
            today = today,
            min = today,
            max = today.plus(DatePeriod(days = 365 + 24 * 7)),
            confirm = { stringResource(Res.string.pick_day_use, Dates.dayMonthLong(it).resolve()) },
            onPick = { d -> vm.update { it.copy(raceDate = d) } },
            onDismiss = { choice = null },
        )
        PlanChoice.START_DAY -> DaySheet(
            title = stringResource(Res.string.pick_day),
            initial = s.startDate ?: today,
            today = today,
            min = today,
            max = today.plus(DatePeriod(days = 365)),
            confirm = { if (it == today) stringResource(Res.string.plan_starts_today) else stringResource(Res.string.pick_day_use, Dates.dayMonthLong(it).resolve()) },
            onPick = { d -> vm.update { it.copy(startDate = d.takeIf { it != today }) } },
            onDismiss = { choice = null },
        )
        PlanChoice.TARGET -> TargetTimeSheet(s, { seconds -> vm.update { it.copy(targetTime = seconds?.let(TrainingFormat::clock).orEmpty()) } }) { choice = null }
        PlanChoice.RESULT -> ResultSheet(s, { distance, seconds -> vm.update { it.copy(resultDistance = distance, resultTime = TrainingFormat.clock(seconds)) } }) { choice = null }
        PlanChoice.WEEKLY -> MinutesSheet(
            stringResource(Res.string.plan_running_a_week), s.weeklyMinutes.toIntOrNull() ?: 180, 24,
            { minutes -> vm.update { it.copy(weeklyMinutes = minutes?.toString().orEmpty()) } },
        ) { choice = null }
        PlanChoice.LONGEST -> MinutesSheet(
            stringResource(Res.string.plan_longest_recent_run), s.longestMinutes.toIntOrNull() ?: 60, 8,
            { minutes -> vm.update { it.copy(longestMinutes = minutes?.toString().orEmpty()) } },
        ) { choice = null }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 4.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)

@Composable
private fun GoalTile(title: String, note: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            this.selected = selected
            role = Role.RadioButton
        },
        shape = MaterialTheme.shapes.large,
        color = if (selected) FitColors.White else FitColors.Raised,
        contentColor = if (selected) FitColors.OnAccent else FitColors.White,
    ) {
        Column(Modifier.heightIn(min = 80.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(note, style = MaterialTheme.typography.bodyMedium, color = if (selected) FitColors.Bar else FitColors.Muted)
        }
    }
}

/** "Set my paces from": one of your records, another time, or none. */
@Composable
private fun ResultRows(s: PlanFormState, vm: PlanDraftViewModel, onOther: () -> Unit) {
    val seconds = TrainingFormat.parseTime(s.resultTime)
    val records = s.records
    val picked = records.firstOrNull { it.distance == s.resultDistance && it.seconds == seconds }
    val other = s.resultDistance != null && picked == null
    SectionTitle(stringResource(Res.string.plan_set_paces_from), remark = if (records.isNotEmpty()) stringResource(Res.string.plan_your_records) else null)
    RowsCard(
        buildList<@Composable () -> Unit> {
            records.forEach { r ->
                add {
                    ChoiceRow(
                        stringResource(Res.string.plan_result_value, resultName(r.distance, s.units), TrainingFormat.clock(r.seconds)),
                        Dates.dayMonthYear(r.on).resolve(), r == picked,
                    ) { vm.update { it.copy(resultDistance = r.distance, resultTime = TrainingFormat.clock(r.seconds)) } }
                }
            }
            add {
                val distance = s.resultDistance
                if (other) {
                    ChoiceRow(stringResource(Res.string.plan_result_value, resultName(distance, s.units), s.resultTime), stringResource(Res.string.plan_you_entered_this), true, onOther)
                } else {
                    ChoiceRow(stringResource(Res.string.plan_another_time), stringResource(Res.string.plan_another_time_text), false, onOther)
                }
            }
            add {
                ChoiceRow(stringResource(Res.string.plan_no_result), stringResource(Res.string.plan_no_result_text), s.resultDistance == null) {
                    vm.update { it.copy(resultDistance = null, resultTime = "") }
                }
            }
        },
    )
    s.errors["recentResult"]?.let { FieldError(it.resolve()) }
}

@Composable
private fun resultName(d: ResultDistance, units: UnitSystem): String =
    if (d.meters > 10_000 || units == UnitSystem.IMPERIAL) stringResource(d.label) else ActivityFormat.distanceRound(d.meters.toDouble(), units)?.resolve().orEmpty()

@Composable
private fun ChoiceRow(title: String, remark: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(remark, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        if (selected) DayStateMark(DayState.DONE) else Box(Modifier.size(30.dp).border(2.dp, FitColors.Ring, CircleShape))
    }
}

/** Times worth aiming for from where [now] is: round ones, each faster than the last. */
internal fun targetIdeas(now: Int): List<Int> {
    fun down(value: Double, step: Int) = (value / step).toInt() * step
    val long = now >= 3600
    return listOf(now, down(now * 0.987, if (long) 60 else 30), down(now * 0.965, if (long) 300 else 60), down(now * 0.92, if (long) 300 else 60))
        .fold(emptyList()) { acc, t -> if (acc.isEmpty() || t < acc.last()) acc + t else acc }
}

@Composable
private fun TargetTimeSheet(s: PlanFormState, onUse: (Int?) -> Unit, onDismiss: () -> Unit) {
    val meters = TrainingFormat.raceMeters(s.goal) ?: return
    val now = s.predictions[meters]
    var seconds by remember { mutableIntStateOf(TrainingFormat.parseTime(s.targetTime) ?: now ?: (meters * 360 / 1000 / 300 * 300)) }
    // A time from a tile needn't be a multiple of five seconds: it then gets its own place on the wheel.
    var exact by remember { mutableIntStateOf(seconds) }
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
        if (now != null) {
            val names = listOf(Res.string.plan_idea_now, Res.string.plan_idea_bit, Res.string.plan_idea_faster, Res.string.plan_idea_big)
            TileGrid(
                targetIdeas(now).mapIndexed { i, t ->
                    { m: Modifier ->
                        PickTile(TrainingFormat.clock(t), {
                            exact = t
                            seconds = t
                        }, m, label = stringResource(names[i]), selected = t == seconds)
                    }
                },
                Modifier.padding(bottom = 14.dp),
            )
        }
        TimeWheels(seconds, { seconds = it }, exact = exact)
    }
}

/** A race or time trial of your own: its distance and time. */
@Composable
private fun ResultSheet(s: PlanFormState, onUse: (ResultDistance, Int) -> Unit, onDismiss: () -> Unit) {
    var distance by remember { mutableStateOf(s.resultDistance ?: ResultDistance.FIVE_K) }
    var seconds by remember { mutableIntStateOf(TrainingFormat.parseTime(s.resultTime) ?: usualTime(distance)) }
    val start = remember { seconds }
    val words = stringResource(Res.string.plan_result_value, resultName(distance, s.units), TrainingFormat.clock(seconds))
    FitSheet(
        title = words,
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, TrainingFormat.clock(seconds)), { sheet.close { onUse(distance, seconds) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = seconds > 0)
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        TileGrid(
            ResultDistance.entries.map { d ->
                { m: Modifier ->
                    PickTile(stringResource(d.label), {
                        // A time nobody touched goes with its distance.
                        if (seconds == usualTime(distance)) seconds = usualTime(d)
                        distance = d
                    }, m, selected = d == distance)
                }
            },
        )
        TimeWheels(seconds, { seconds = it }, Modifier.padding(top = 14.dp), exact = start)
    }
}

/** Where the wheels start for a distance: six minutes a kilometre, only to begin near something likely. */
private fun usualTime(d: ResultDistance): Int = d.meters * 360 / 1000 / 300 * 300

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
