package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.DayCircle
import io.fitplatform.designsystem.DayState
import io.fitplatform.designsystem.DayStateMark
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitBar
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.part
import io.fitplatform.designsystem.smoothThrough
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.break_button
import io.fitplatform.shared.resources.calendar_about
import io.fitplatform.shared.resources.calendar_add_on
import io.fitplatform.shared.resources.calendar_add_single
import io.fitplatform.shared.resources.calendar_add_workout
import io.fitplatform.shared.resources.calendar_day_holds
import io.fitplatform.shared.resources.calendar_day_today
import io.fitplatform.shared.resources.calendar_day_workout_done
import io.fitplatform.shared.resources.calendar_day_workout_missed
import io.fitplatform.shared.resources.calendar_day_workout_planned
import io.fitplatform.shared.resources.calendar_day_workout_skipped
import io.fitplatform.shared.resources.calendar_mark_done
import io.fitplatform.shared.resources.calendar_mark_missed
import io.fitplatform.shared.resources.calendar_mark_not_run
import io.fitplatform.shared.resources.calendar_mark_planned
import io.fitplatform.shared.resources.calendar_mode_month
import io.fitplatform.shared.resources.calendar_mode_week
import io.fitplatform.shared.resources.calendar_next_month
import io.fitplatform.shared.resources.calendar_next_week
import io.fitplatform.shared.resources.calendar_no_plan
import io.fitplatform.shared.resources.calendar_no_plan_text
import io.fitplatform.shared.resources.calendar_not_in_plan
import io.fitplatform.shared.resources.calendar_not_saved_month
import io.fitplatform.shared.resources.calendar_not_saved_title
import io.fitplatform.shared.resources.calendar_not_saved_week
import io.fitplatform.shared.resources.calendar_nothing_planned
import io.fitplatform.shared.resources.calendar_open_week
import io.fitplatform.shared.resources.calendar_phase
import io.fitplatform.shared.resources.calendar_plan_until
import io.fitplatform.shared.resources.calendar_plan_week
import io.fitplatform.shared.resources.calendar_previous_month
import io.fitplatform.shared.resources.calendar_previous_week
import io.fitplatform.shared.resources.calendar_rest_day
import io.fitplatform.shared.resources.calendar_run_may_match
import io.fitplatform.shared.resources.calendar_this_week
import io.fitplatform.shared.resources.calendar_today
import io.fitplatform.shared.resources.calendar_totals_incomplete
import io.fitplatform.shared.resources.calendar_week_no_running
import io.fitplatform.shared.resources.calendar_week_not_saved
import io.fitplatform.shared.resources.calendar_week_of
import io.fitplatform.shared.resources.calendar_week_planned_time_unknown
import io.fitplatform.shared.resources.calendar_weeks
import io.fitplatform.shared.resources.calendar_your_plans
import io.fitplatform.shared.resources.home_make_plan
import io.fitplatform.shared.resources.plan_paused_since_short
import io.fitplatform.shared.resources.plan_race_on
import io.fitplatform.shared.resources.tab_plan
import io.fitplatform.shared.resources.week_row_of
import io.fitplatform.shared.resources.week_row_planned
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Plan: a week at a time as bars with its days below, or a month as circles with its weeks below. */
@Composable
fun CalendarScreen(
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenPlan: (String) -> Unit,
    onNewPlan: () -> Unit,
    onAllPlans: () -> Unit,
    onNewWorkout: (LocalDate) -> Unit,
) {
    val vm = koinViewModel<CalendarViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val advisor = koinViewModel<AdviceViewModel>()
    val adviceState by advisor.state.collectAsStateWithLifecycle()
    var takingBreak by remember { mutableStateOf(false) }

    // Fetch whenever the tab comes back, so changes made on a workout's page or another device show.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        advisor.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(adviceState.changed) { if (adviceState.changed > 0) vm.refresh() }

    val week = s.week
    val isMonth = s.mode == CalendarMode.MONTH
    val hasContent = if (isMonth) s.monthMondays.any { it in s.weeks } else week != null

    FitPage(
        sky = true,
        top = { if (isMonth) SkyTop { Pager(s, true, null, vm::previous, vm::next) } else WeekTop(week, s, vm::previous, vm::next) },
        bar = {
            val plan = s.currentPlan
            val (n, of) = if (plan != null && !isMonth) planWeek(plan, s.weekStart) else 0 to 0
            PageTitle(if (n in 1..of) stringResource(Res.string.calendar_week_of, n, of) else stringResource(Res.string.tab_plan))
            if (!s.isCurrent) FitTextButton(stringResource(Res.string.calendar_today), vm::current)
            RoundButton(
                FitIcons.Plus, stringResource(Res.string.calendar_add_workout),
                // On today, or on a later week's Monday: workouts are for what is still to come.
                { onNewWorkout(if (isMonth) s.today else maxOf(s.weekStart, s.today)) },
                Modifier.testTag(TestTags.ADD_WORKOUT),
            )
        },
        refreshing = s.refreshing && hasContent,
        onRefresh = vm::refresh,
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        adviceParts(adviceState, s.today, s.units, advisor)
        part(key = "mode") {
            FitSegments(
                listOf(CalendarMode.WEEK to stringResource(Res.string.calendar_mode_week), CalendarMode.MONTH to stringResource(Res.string.calendar_mode_month)),
                s.mode, vm::setMode, container = FitColors.Top,
                tag = { if (it == CalendarMode.WEEK) TestTags.MODE_WEEK else TestTags.MODE_MONTH },
            )
        }
        if (isMonth) part(key = "month", top = 12.dp) { FitCard(padding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)) { MonthGrid(s, vm::openDay) } }
        when {
            isMonth && hasContent -> monthParts(s, vm::showWeek)
            !isMonth && week != null -> weekParts(week, s, onOpenWorkout, onOpenActivity, onOpenPlan, onNewPlan, onNewWorkout)
            !s.loaded || s.refreshing -> loadingPart()
            else -> part(key = "unavailable") {
                EmptyState(
                    icon = FitIcons.Calendar,
                    title = stringResource(Res.string.calendar_not_saved_title),
                    message = stringResource(if (isMonth) Res.string.calendar_not_saved_month else Res.string.calendar_not_saved_week),
                    action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
                )
            }
        }
        // Past plans and drafts, which the plan's own card doesn't lead to.
        part(key = "plans", top = 12.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.currentPlan?.status == PlanStatus.ACTIVE && adviceState.news.currentBreak == null) {
                    FitSecondaryButton(stringResource(Res.string.break_button), { takingBreak = true }, Modifier.weight(1f).testTag(TestTags.BREAK_ASK), enabled = !adviceState.busy)
                }
                FitSecondaryButton(stringResource(Res.string.calendar_your_plans), onAllPlans, Modifier.weight(1f))
            }
        }
    }

    val plan = s.currentPlan
    if (takingBreak && plan != null) {
        val last = plan.raceDate?.minus(DatePeriod(days = 1)) ?: plan.endDate
        val first = maxOf(s.today, plan.startDate)
        if (first <= last) BreakSheet(s.today, first, last, advisor::startBreak) { takingBreak = false }
    }
}

/** "8 of 33 km" and "22 to 28 December" with the ways to the weeks beside it; for a month only its name. */
@Composable
private fun Pager(s: CalendarUiState, isMonth: Boolean, week: CalendarWeek?, onPrevious: () -> Unit, onNext: () -> Unit) {
    val see = FitColors.Ground.copy(alpha = 0.34f)
    val dates = (if (isMonth) TrainingFormat.monthTitle(s.month) else Dates.longRange(s.weekStart, s.weekStart.plus(DatePeriod(days = 6)))).resolve()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).padding(start = 0.dp).then(if (week != null) Modifier.testTag(TestTags.CALENDAR_WEEK) else Modifier).semantics(mergeDescendants = true) { }) {
            if (week != null) {
                val (done, remark) = weekWords(week, s.today, s.units)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(done?.resolve() ?: "—", Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                    Text(remark.resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = FitColors.OnSky, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(dates, style = if (isMonth) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge, color = FitColors.OnSky)
        }
        RoundButton(
            FitIcons.ChevronLeft, stringResource(if (isMonth) Res.string.calendar_previous_month else Res.string.calendar_previous_week),
            onPrevious, Modifier.testTag(TestTags.PREVIOUS_WEEK), container = see,
        )
        RoundButton(
            FitIcons.ChevronRight, stringResource(if (isMonth) Res.string.calendar_next_month else Res.string.calendar_next_week),
            onNext, Modifier.testTag(TestTags.NEXT_WEEK), container = see,
        )
    }
}

/** The week as a trail: a stop a day, as high as the day is long, and its letter under it. */
@Composable
private fun WeekTop(week: CalendarWeek?, s: CalendarUiState, onPrevious: () -> Unit, onNext: () -> Unit) {
    val matched = week.matchedActivities()
    val days = remember(week, s.weekStart, s.today, s.units) {
        (0 until 7).map { i ->
            val date = s.weekStart.plus(DatePeriod(days = i))
            date to week?.days?.firstOrNull { it.date == date }?.let { dayGlance(it, s.today, s.units) }
        }
    }
    val trail = remember(days, s.today) { weekTrail(days.map { (date, g) -> g to (date == s.today) }) }
    SkyTop(
        hills = trail.first, room = 196.dp, lines = WeekLine, dots = trail.second,
        ground = {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 6.dp)) {
                days.forEach { (date, _) ->
                    val description = dayDescription(date, week?.days?.firstOrNull { it.date == date }, s.today, matched).resolve()
                    // The day is its letter and its stop on the trail above it, tall enough to find with a finger and a screen reader.
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = description }, Alignment.BottomCenter) {
                        Text(
                            TrainingFormat.shortDayName(date.dayOfWeek).resolve().take(1),
                            style = MaterialTheme.typography.titleSmall, color = if (date == s.today) FitColors.Accent else FitColors.Muted,
                        )
                    }
                }
            }
        },
    ) { Pager(s, false, week, onPrevious, onNext) }
}

private val WeekLine = listOf(SkyLine(TrailColor, dotted = true))

/** The hills and stops of a week: each day's glance, and whether it is today. */
internal fun weekTrail(days: List<Pair<DayGlance?, Boolean>>): Pair<SkyHills, List<SkyDot>> {
    val most = days.maxOf { it.first?.seconds ?: 0 }.coerceAtLeast(1)
    val heights = days.map { (g, _) -> 46f + 74f * (g?.seconds ?: 0) / most }
    val half = 0.5f / days.size
    val hills = SkyHills.behind({ x, w -> smoothThrough(heights, (x / w - half) / (1 - 2 * half)) }, lift = 80f)
    val dots = days.mapIndexed { i, (g, today) ->
        val at = half + i * 2 * half
        val rest = g == null || g.empty
        when {
            today -> SkyDot(at, 9.dp, FitColors.Accent, pulse = true)
            rest -> SkyDot(at, 4.dp, FitColors.Muted)
            g.state == DayState.DONE -> SkyDot(at, 7.dp, FitColors.Done)
            g.state == DayState.MISSED || g.state == DayState.SKIPPED -> SkyDot(at, 5.dp, FitColors.Muted)
            else -> SkyDot(at, 7.dp, FitColors.White)
        }
    }
    return hills to dots
}

private fun LazyListScope.weekParts(
    week: CalendarWeek,
    s: CalendarUiState,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenPlan: (String) -> Unit,
    onNewPlan: () -> Unit,
    onNewWorkout: (LocalDate) -> Unit,
) {
    part(key = "plan", top = 12.dp) { PlanCard(s.currentPlan, week, s.today, onOpenPlan, onNewPlan) }
    // A run matched to a workout shows on the workout, not again on its own.
    val matched = week.matchedActivities()
    val plan = s.currentPlan
    // With a plan, every day is part of it, rest days too. Without one, only the days that have something.
    val days = if (plan != null) week.days else week.days.filter { d -> d.workouts.isNotEmpty() || d.activities.any { it.id !in matched } }
    days.forEachIndexed { i, day ->
        part(key = day.date.toString(), top = if (i == 0) 10.dp else 0.dp) {
            if (i > 0) RowLine()
            DayRow(day, s, matched, onOpenWorkout, onOpenActivity, onNewWorkout)
        }
    }
    if (leavesOut(week.planned) || leavesOut(week.actual)) part(key = "incomplete", top = 10.dp) { SmallNote(stringResource(Res.string.calendar_totals_incomplete)) }
    if (plan == null && week.days.any { it.date >= s.today }) {
        part(key = "add-on", top = if (days.isEmpty()) 22.dp else 26.dp) { AddOnDay(week, s.today, onNewWorkout) }
    }
}

/** No plan: the week's days in a row, to put a single workout on one still to come, instead of a row a day. */
@Composable
private fun AddOnDay(week: CalendarWeek, today: LocalDate, onNewWorkout: (LocalDate) -> Unit) {
    Text(stringResource(Res.string.calendar_add_single), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.ADD_ON_DAY), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        week.days.forEach { day ->
            val open = day.date >= today
            val isToday = day.date == today
            val name = TrainingFormat.shortDayName(day.date.dayOfWeek).resolve()
            val add = stringResource(Res.string.calendar_add_on, TrainingFormat.dayName(day.date.dayOfWeek).resolve())
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                    .then(if (open) Modifier.background(FitColors.Top).clickable(onClickLabel = add, role = Role.Button) { onNewWorkout(day.date) } else Modifier)
                    .padding(vertical = 10.dp)
                    .semantics(mergeDescendants = true) { },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(name, style = MaterialTheme.typography.labelMedium, color = if (isToday) FitColors.Accent else FitColors.Muted, maxLines = 1, softWrap = false)
                Text(day.date.day.toString(), style = MaterialTheme.typography.titleMedium, color = if (isToday) FitColors.Accent else if (open) FitColors.White else FitColors.Muted)
                if (open) Icon(FitIcons.Plus, null, Modifier.padding(top = 4.dp).size(16.dp), tint = FitColors.Muted) else Box(Modifier.padding(top = 4.dp).size(16.dp))
            }
        }
    }
}

/** Which of the plan's weeks holds [monday], from 1, and how many there are. */
internal fun planWeek(plan: PlanSummary, monday: LocalDate): Pair<Int, Int> {
    val first = TrainingFormat.monday(plan.startDate)
    return first.daysUntil(monday) / 7 + 1 to first.daysUntil(TrainingFormat.monday(plan.endDate)) / 7 + 1
}

@Composable
private fun PlanCard(plan: PlanSummary?, week: CalendarWeek, today: LocalDate, onOpenPlan: (String) -> Unit, onNewPlan: () -> Unit) {
    if (plan == null) {
        FitCard {
            Text(stringResource(Res.string.calendar_no_plan), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(Res.string.calendar_no_plan_text), Modifier.padding(top = 2.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            FitPrimaryButton(stringResource(Res.string.home_make_plan), onNewPlan, Modifier.fillMaxWidth().testTag(TestTags.NEW_PLAN))
        }
        return
    }
    val title = TrainingFormat.planTitle(plan.goal).resolve()
    val (n, of) = planWeek(plan, week.startsOn)
    val ends = plan.raceDate?.let { uiText(Res.string.plan_race_on, Dates.dayMonthLong(it)) } ?: uiText(Res.string.calendar_plan_until, Dates.dayMonthLong(plan.endDate))
    val phase = week.phase?.takeIf { week.planId == plan.id }?.let { uiText(Res.string.calendar_phase, TrainingFormat.phase(it)) }
    val paused = if (plan.status == PlanStatus.PAUSED) uiText(Res.string.plan_paused_since_short, Dates.dayMonthLong(plan.pausedOn ?: today)) else null
    FitCard(onClick = { onOpenPlan(plan.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (n in 1..of) stringResource(Res.string.calendar_plan_week, title, n, of) else title, style = MaterialTheme.typography.titleMedium)
                Text((if (paused != null) listOf(paused) else listOfNotNull(ends, phase)).joinedBy(", ").resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

@Composable
private fun DayRow(
    day: CalendarDay,
    s: CalendarUiState,
    matched: Set<String>,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onNewWorkout: (LocalDate) -> Unit,
) {
    val isToday = day.date == s.today
    Row(Modifier.fillMaxWidth().testTag(TestTags.CALENDAR_DAY), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            Modifier.width(44.dp).padding(top = 12.dp).semantics(mergeDescendants = true) { },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                TrainingFormat.shortDayName(day.date.dayOfWeek).resolve(),
                style = MaterialTheme.typography.labelMedium, color = if (isToday) FitColors.Accent else FitColors.Muted, maxLines = 1, softWrap = false,
            )
            Text(day.date.day.toString(), style = MaterialTheme.typography.titleLarge, color = if (isToday) FitColors.Accent else FitColors.White)
        }
        Column(Modifier.weight(1f)) {
            val others = day.activities.filter { it.id !in matched }
            day.workouts.forEach { w -> WorkoutRow(w, s.today, s.units) { onOpenWorkout(w.id) } }
            val plan = s.currentPlan
            others.forEach { a -> OtherRow(a, extra = plan != null && day.date >= plan.startDate, s.units) { onOpenActivity(a.id) } }
            if (day.workouts.isEmpty() && others.isEmpty()) {
                EmptyDay(day, onAdd = if (day.date >= s.today) ({ onNewWorkout(day.date) }) else null)
            }
        }
    }
}

/** A day with nothing on it: a tap puts a workout there, while it is still to come. */
@Composable
private fun EmptyDay(day: CalendarDay, onAdd: (() -> Unit)?) {
    val words = stringResource(if (day.restDay) Res.string.calendar_rest_day else Res.string.calendar_nothing_planned)
    val add = stringResource(Res.string.calendar_add_on, TrainingFormat.dayName(day.date.dayOfWeek).resolve())
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .then(if (onAdd != null) Modifier.clickable(onClickLabel = add, role = Role.Button, onClick = onAdd) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(words, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = FitColors.Muted)
        if (onAdd != null) Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { Icon(FitIcons.Plus, null, Modifier.size(18.dp), tint = FitColors.Muted) }
    }
}

/** A workout of the calendar: its name, its size or how it went, and a mark that says which. */
@Composable
internal fun WorkoutRow(w: PlannedWorkout, today: LocalDate, units: UnitSystem, onClick: () -> Unit) {
    val state = TrainingFormat.state(w, today)
    val label = TrainingFormat.stateLabel(state).resolve()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag(TestTags.WORKOUT_CARD)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = label }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            val undone = state == WorkoutState.MISSED || state == WorkoutState.SKIPPED
            Text(w.definition.name, style = MaterialTheme.typography.titleMedium, color = if (undone) FitColors.Muted else FitColors.White)
            val line = workoutLine(w, units)
            val remark = (if (undone) listOf(TrainingFormat.stateLabel(state), line).joinedBy(", ") else line).resolve()
            if (remark.isNotEmpty()) Text(remark, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            if (w.suggestedActivityId != null && state != WorkoutState.DONE) {
                Text(stringResource(Res.string.calendar_run_may_match), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        DayStateMark(
            when (state) {
                WorkoutState.DONE -> DayState.DONE
                WorkoutState.PLANNED -> if (w.scheduledOn == today) DayState.TODAY else DayState.PLANNED
                WorkoutState.MISSED -> DayState.MISSED
                WorkoutState.SKIPPED -> DayState.SKIPPED
            },
        )
    }
}

/** Something done that no workout asked for. */
@Composable
private fun OtherRow(a: ActivitySummary, extra: Boolean, units: UnitSystem, onClick: () -> Unit) {
    val line = listOfNotNull(
        ActivityFormat.size(a, units),
        ActivityFormat.paceOrSpeedWords(a.sport, a.avgSpeedMps, units).takeIf { (a.distanceM ?: 0.0) > 0 },
        if (extra) uiText(Res.string.calendar_not_in_plan) else null,
    ).joinedBy(", ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(a.name, style = MaterialTheme.typography.titleMedium)
            Text(line.resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        DayStateMark(DayState.DONE)
    }
}

/** For a done workout how it went (measured); otherwise its size, marked as an estimate. */
internal fun workoutLine(w: PlannedWorkout, units: UnitSystem): UiText {
    val c = w.compliance
    if (c != null) {
        return ActivityFormat.inTime(c.distanceMeters?.let { ActivityFormat.distanceRound(it, units) }, c.durationSeconds)
    }
    return listOfNotNull(
        TrainingFormat.roleUnlessNamed(w),
        w.estimate.distanceMeters?.let { ActivityFormat.distanceRound(it.toDouble(), units) },
        w.estimate.durationSeconds?.let { uiText(Res.string.calendar_about, TrainingFormat.hoursMinutes(it)) },
    ).joinedBy(", ")
}

/** How a day of the month stands; null when there is nothing on it. A day whose only activity wasn't a run says so. */
internal fun monthState(day: CalendarDay?, today: LocalDate, units: UnitSystem): DayState? {
    if (day == null) return null
    val g = dayGlance(day, today, units)
    return when {
        g.state == DayState.TODAY -> DayState.TODAY
        g.empty -> null
        g.state == DayState.DONE && day.workouts.none { it.completedActivityId != null } && day.activities.none { it.sport == Sport.RUNNING } -> DayState.OTHER
        else -> g.state
    }
}

/** A day for screen readers, which do not see its marks: "Tue 15 Dec: Long run, planned. Evening Run". */
internal fun dayDescription(date: LocalDate, day: CalendarDay?, today: LocalDate, matched: Set<String>): UiText {
    val head = TrainingFormat.date(date, today.year).let { if (date == today) uiText(Res.string.calendar_day_today, it) else it }
    if (day == null) return head
    val parts = day.workouts.map { w ->
        val state = when (TrainingFormat.state(w, today)) {
            WorkoutState.DONE -> Res.string.calendar_day_workout_done
            WorkoutState.PLANNED -> Res.string.calendar_day_workout_planned
            WorkoutState.SKIPPED -> Res.string.calendar_day_workout_skipped
            WorkoutState.MISSED -> Res.string.calendar_day_workout_missed
        }
        uiText(state, w.definition.name)
    } + day.activities.filter { it.id !in matched }.map { UiText.Plain(it.name) }
    val body = when {
        parts.isNotEmpty() -> parts.joinedBy(". ")
        day.restDay -> uiText(Res.string.calendar_rest_day)
        else -> uiText(Res.string.calendar_nothing_planned)
    }
    return uiText(Res.string.calendar_day_holds, head, body)
}

/** A week in the month's list: "38 of 38 km" done, "47 km planned" for one still to come; in time where distance isn't known. */
internal fun weekLine(week: CalendarWeek?, monday: LocalDate, today: LocalDate, units: UnitSystem): UiText {
    if (week == null) return uiText(Res.string.calendar_week_not_saved)
    val hasPlan = week.planned.seconds > 0 || week.days.any { it.workouts.isNotEmpty() }
    val planned = volumeWords(week.planned, units)
    if (monday > today) {
        return when {
            !hasPlan -> uiText(Res.string.calendar_nothing_planned)
            planned == null -> uiText(Res.string.calendar_week_planned_time_unknown)
            else -> uiText(Res.string.week_row_planned, planned)
        }
    }
    val byDistance = week.planned.meters > 0 && (week.actual.meters > 0 || week.actual.complete)
    val done = if (byDistance) weekNumber(week.actual.meters.toDouble(), units) else TrainingFormat.volumeTime(week.actual)
    val of = if (byDistance) planned else TrainingFormat.volumeTime(week.planned)
    return when {
        hasPlan && of != null -> uiText(Res.string.week_row_of, done ?: UiText.Plain("—"), of)
        week.actual.seconds == 0 && week.actual.meters == 0 && week.actual.complete -> uiText(Res.string.calendar_week_no_running)
        else -> volumeWords(week.actual, units) ?: UiText.Plain("—")
    }
}

@Composable
private fun MonthGrid(s: CalendarUiState, onOpenDay: (LocalDate) -> Unit) {
    val openWeek = stringResource(Res.string.calendar_open_week)
    Column(Modifier.padding(horizontal = 14.dp).testTag(TestTags.CALENDAR_MONTH)) {
        // Day initials: each cell says its own day to screen readers.
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics { }) {
            DayOfWeek.entries.forEach { d ->
                Text(
                    TrainingFormat.shortDayName(d).resolve().take(1), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium, color = FitColors.Muted, textAlign = TextAlign.Center,
                )
            }
        }
        s.monthMondays.forEach { monday ->
            val week = s.weeks[monday]
            val matched = week.matchedActivities()
            // A tap anywhere in a week opens it, so the week is the tap target: a day is a seventh of the width, short of
            // the 48dp a target needs on narrower phones. Screen readers read the row as its days, one after another.
            Row(
                Modifier.fillMaxWidth().clip(CircleShape)
                    .clickable(onClickLabel = openWeek, role = Role.Button) { onOpenDay(monday) }
                    .padding(vertical = 4.dp),
            ) {
                (0 until 7).forEach { i ->
                    val date = monday.plus(DatePeriod(days = i))
                    val day = week?.days?.firstOrNull { it.date == date }
                    val description = dayDescription(date, day, s.today, matched).resolve()
                    Box(Modifier.weight(1f).clearAndSetSemantics { contentDescription = description }, contentAlignment = Alignment.Center) {
                        val state = monthState(day, s.today, s.units) ?: DayState.TODAY.takeIf { date == s.today }
                        DayCircle(date.day.toString(), state, muted = date.month != s.month.month && state != DayState.OTHER)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.monthParts(s: CalendarUiState, onOpenWeek: (LocalDate) -> Unit) {
    part(key = "legend", top = 16.dp) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Legend(DayState.DONE, Res.string.calendar_mark_done)
            Legend(DayState.PLANNED, Res.string.calendar_mark_planned)
            Legend(DayState.MISSED, Res.string.calendar_mark_missed)
            Legend(DayState.OTHER, Res.string.calendar_mark_not_run)
        }
    }
    part(key = "weeks-title", top = 22.dp) {
        SectionTitle(stringResource(Res.string.calendar_weeks))
    }
    val longest = s.monthMondays.maxOf { m -> s.weeks[m]?.let { maxOf(it.planned.seconds, it.actual.seconds) } ?: 0 }.coerceAtLeast(1)
    s.monthMondays.forEachIndexed { i, monday ->
        part(key = monday.toString()) {
            if (i > 0) RowLine()
            MonthWeek(s.weeks[monday], monday, s, longest) { onOpenWeek(monday) }
        }
    }
}

@Composable
private fun Legend(state: DayState, label: StringResource) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        // A dot of the same kind, too small for the tick.
        if (state == DayState.DONE || state == DayState.OTHER) {
            Box(Modifier.size(13.dp).background(if (state == DayState.DONE) FitColors.Done else FitColors.Bar, CircleShape))
        } else {
            DayStateMark(state, size = 13.dp)
        }
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    }
}

@Composable
private fun MonthWeek(week: CalendarWeek?, monday: LocalDate, s: CalendarUiState, longest: Int, onClick: () -> Unit) {
    val thisWeek = monday == TrainingFormat.monday(s.today)
    Column(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(Res.string.calendar_open_week), role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(vertical = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (thisWeek) stringResource(Res.string.calendar_this_week) else Dates.longRange(monday, monday.plus(DatePeriod(days = 6))).resolve(),
                Modifier.weight(1f).alignByBaseline(),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(weekLine(week, monday, s.today, s.units).resolve(), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted, textAlign = TextAlign.End)
        }
        // As long as the week is, next to the month's longest, and filled as far as it was done.
        val size = week?.let { maxOf(it.planned.seconds, it.actual.seconds) } ?: 0
        if (size > 0) {
            Box(Modifier.padding(top = 10.dp).fillMaxWidth((size.toFloat() / longest).coerceIn(0.05f, 1f)).height(8.dp)) {
                FitBar(week!!.actual.seconds.toFloat() / size, color = if (thisWeek) FitColors.Accent else FitColors.Done)
            }
        }
    }
}
