package io.streethold.shared.calendar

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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.streethold.contracts.api.activity.Sport
import io.streethold.contracts.api.plan.PlanFocus
import io.streethold.contracts.api.plan.PlanStatus
import io.streethold.contracts.api.plan.TrainingGoal
import io.streethold.contracts.api.profile.UnitSystem
import io.streethold.designsystem.DayCircle
import io.streethold.designsystem.DayState
import io.streethold.designsystem.DayStateMark
import io.streethold.designsystem.EmptyState
import io.streethold.designsystem.FitBar
import io.streethold.designsystem.FitCard
import io.streethold.designsystem.FitColors
import io.streethold.designsystem.FitIcons
import io.streethold.designsystem.FitPage
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitSecondaryButton
import io.streethold.designsystem.FitSheet
import io.streethold.designsystem.FitTextButton
import io.streethold.designsystem.RoundButton
import io.streethold.designsystem.RowLine
import io.streethold.designsystem.RowsCard
import io.streethold.designsystem.SectionTitle
import io.streethold.designsystem.SmallNote
import io.streethold.designsystem.headlineFor
import io.streethold.designsystem.part
import io.streethold.domain.ActivitySummary
import io.streethold.domain.CalendarDay
import io.streethold.domain.CalendarWeek
import io.streethold.domain.PlanSummary
import io.streethold.domain.PlannedWorkout
import io.streethold.shared.Dates
import io.streethold.shared.UiText
import io.streethold.shared.activities.ActivityFormat
import io.streethold.shared.friends.NoticesBell
import io.streethold.shared.home.FirstTab
import io.streethold.shared.home.HomeViewModel
import io.streethold.shared.home.WeekDone
import io.streethold.shared.home.firstWords
import io.streethold.shared.home.lookingBack
import io.streethold.shared.home.todayHint
import io.streethold.shared.joinedBy
import io.streethold.shared.record.RecordSports
import io.streethold.shared.resolve
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.action_try_again
import io.streethold.shared.resources.break_button
import io.streethold.shared.resources.calendar_about
import io.streethold.shared.resources.calendar_add_on
import io.streethold.shared.resources.calendar_add_workout
import io.streethold.shared.resources.calendar_day_holds
import io.streethold.shared.resources.calendar_day_today
import io.streethold.shared.resources.calendar_day_workout_done
import io.streethold.shared.resources.calendar_day_workout_missed
import io.streethold.shared.resources.calendar_day_workout_planned
import io.streethold.shared.resources.calendar_day_workout_skipped
import io.streethold.shared.resources.calendar_mark_done
import io.streethold.shared.resources.calendar_mark_missed
import io.streethold.shared.resources.calendar_mark_not_run
import io.streethold.shared.resources.calendar_mark_planned
import io.streethold.shared.resources.calendar_mode_month
import io.streethold.shared.resources.calendar_next_month
import io.streethold.shared.resources.calendar_next_week
import io.streethold.shared.resources.calendar_not_in_plan
import io.streethold.shared.resources.calendar_not_saved_month
import io.streethold.shared.resources.calendar_not_saved_title
import io.streethold.shared.resources.calendar_not_saved_week
import io.streethold.shared.resources.calendar_nothing_planned
import io.streethold.shared.resources.calendar_open_week
import io.streethold.shared.resources.calendar_phase
import io.streethold.shared.resources.calendar_plan_start
import io.streethold.shared.resources.calendar_plan_starts
import io.streethold.shared.resources.calendar_plan_until
import io.streethold.shared.resources.calendar_previous_month
import io.streethold.shared.resources.calendar_previous_week
import io.streethold.shared.resources.calendar_rest_day
import io.streethold.shared.resources.calendar_run_may_match
import io.streethold.shared.resources.calendar_this_week
import io.streethold.shared.resources.calendar_today
import io.streethold.shared.resources.calendar_totals_incomplete
import io.streethold.shared.resources.calendar_week_no_running
import io.streethold.shared.resources.calendar_week_not_saved
import io.streethold.shared.resources.calendar_week_of
import io.streethold.shared.resources.calendar_week_planned_time_unknown
import io.streethold.shared.resources.calendar_weeks
import io.streethold.shared.resources.calendar_your_plans
import io.streethold.shared.resources.plan_back_to_week
import io.streethold.shared.resources.plan_paused_since_short
import io.streethold.shared.resources.plan_race_on
import io.streethold.shared.resources.plan_today
import io.streethold.shared.resources.plan_up_the_road
import io.streethold.shared.resources.plan_window_km
import io.streethold.shared.resources.plan_window_mile
import io.streethold.shared.resources.record_start
import io.streethold.shared.resources.tab_home
import io.streethold.shared.resources.tab_plan
import io.streethold.shared.resources.week_row_of
import io.streethold.shared.resources.week_row_planned
import io.streethold.shared.town.AlsoRow
import io.streethold.shared.town.CARD_GAP
import io.streethold.shared.ui.PageTitle
import io.streethold.shared.ui.SkyLineText
import io.streethold.shared.ui.SkyTop
import io.streethold.shared.ui.TestTags
import io.streethold.shared.ui.loadingPart
import io.streethold.shared.ui.messagePart
import io.streethold.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Plan, the page the app opens on while a plan runs ([first]): a week at a time as a street of seven houses with the coming weeks up the road, or a month as circles with its weeks below. Without a plan, where the next one starts. */
@Composable
fun CalendarScreen(
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenPlan: (String) -> Unit,
    onNewPlan: (PlanAim) -> Unit,
    onAllPlans: () -> Unit,
    onNewWorkout: (LocalDate) -> Unit,
    onRecord: () -> Unit,
    onOpenRace: (String) -> Unit,
    onOpenWeek: (LocalDate) -> Unit,
    onWatchYear: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotices: () -> Unit,
) {
    val vm = koinViewModel<CalendarViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val advisor = koinViewModel<AdviceViewModel>()
    val adviceState by advisor.state.collectAsStateWithLifecycle()
    var takingBreak by remember { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }

    // Fetch whenever the tab comes back, so changes made on a workout's page or another device show.
    val days = koinViewModel<HomeViewModel>()
    val home by days.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        advisor.refresh()
        days.refresh(calendar = false)
        onPauseOrDispose { }
    }
    LaunchedEffect(home.brought) {
        if (home.brought > 0) {
            vm.refresh()
            advisor.refresh()
        }
    }
    LaunchedEffect(adviceState.changed) { if (adviceState.changed > 0) vm.refresh() }

    val week = s.week
    val start = s.withoutPlan
    // The tab says what the page is.
    val tab = koinInject<FirstTab>()
    LaunchedEffect(start, s.currentPlan != null) { if (start || s.currentPlan != null) tab.now(onPlan = !start) }
    var goal by rememberSaveable { mutableStateOf(TrainingGoal.TEN_K) }
    var focus by rememberSaveable { mutableStateOf<PlanFocus?>(null) }
    val aim = PlanAim(goal, focus)
    val isMonth = s.mode == CalendarMode.MONTH
    val hasContent = if (isMonth) s.monthMondays.any { it in s.weeks } else week != null

    val street = remember(week, s.weekStart, s.today, s.currentPlan) { weekStreet(s.weekStart, week, s.today, s.currentPlan) }
    val stands = street.any { it.plot != Plot.Nothing }

    val words = firstWords(home, onOpenSettings)
    val lastMonday = TrainingFormat.monday(s.today).minus(DatePeriod(days = 7))
    val weekDone = remember(s.weeks, s.currentPlan, s.today) { WeekDone.of(s.weeks[lastMonday], s.currentPlan, s.today) }
    val back = lookingBack(days, home, weekDone, onOpenWeek, { vm.showWeek(lastMonday) }, onWatchYear)
    val hint = todayHint(home, s.toDo)

    // The page of a plan just made opens at its top, not where the start page had been scrolled to. So do the month and the week.
    val list = rememberSaveable(start, isMonth, saver = LazyListState.Saver) { LazyListState() }

    FitPage(
        state = list,
        sky = true,
        top = {
            when {
                start && !stands -> PlanStartTop(aim)
                // Nothing known yet: no week to page from.
                s.currentPlan == null && !start -> SkyTop(room = 196.dp)
                isMonth -> SkyTop { Pager(s, vm::previous, vm::next) }
                else -> WeekStreetTop(street, s, { opened = it.date.toString() }) { WeekWords(s, vm::previous, vm::next) }
            }
        },
        bar = {
            val plan = s.currentPlan
            val (n, of) = if (plan != null && !isMonth) planWeek(plan, s.weekStart) else 0 to 0
            PageTitle(if (n in 1..of) stringResource(Res.string.calendar_week_of, n, of) else stringResource(if (start) Res.string.tab_home else Res.string.tab_plan))
            if (s.currentPlan != null && !s.isCurrent) FitTextButton(stringResource(if (s.startsLater != null) Res.string.calendar_plan_start else Res.string.calendar_today), vm::current)
            NoticesBell(onOpenNotices)
            RoundButton(
                FitIcons.Plus, stringResource(Res.string.calendar_add_workout),
                // On today, or on a later week's Monday: workouts are for what is still to come.
                { onNewWorkout(if (isMonth || start) s.today else maxOf(s.weekStart, s.today)) },
                Modifier.testTag(TestTags.ADD_WORKOUT),
            )
        },
        refreshing = s.refreshing && hasContent,
        onRefresh = vm::refresh,
    ) {
        messagePart(s.message, s.messageIsError, vm::dismissMessage)
        words()
        if (start) planStartParts(
            s, aim, titled = stands,
            onAim = {
                goal = it.goal
                focus = it.focus
            },
            onNewPlan, onOpenWorkout,
        )
        if (s.currentPlan != null) adviceParts(adviceState, s.today, s.units, advisor)
        s.toFeel?.let { w ->
            part(key = "feeling") {
                Box(Modifier.padding(bottom = 14.dp)) {
                    FeelingCard("${Dates.weekday(w.scheduledOn.dayOfWeek).resolve()}, ${w.title.resolve()}", null, enabled = true) { f -> vm.setFeeling(w.id, f, advisor::refresh) }
                }
            }
        }
        s.currentPlan?.takeIf { it.raceAhead(s.today, within = RACE_DAYS) }?.let { p -> part(key = "race") { Box(Modifier.padding(bottom = 14.dp)) { RaceCard(p, s.today) { onOpenRace(p.id) } } } }
        if (isMonth && s.currentPlan != null) part(key = "mode") { FitSecondaryButton(stringResource(Res.string.plan_back_to_week), { vm.setMode(CalendarMode.WEEK) }, Modifier.testTag(TestTags.MODE_WEEK), icon = FitIcons.ChevronLeft) }
        if (isMonth && s.currentPlan != null) part(key = "month", top = 12.dp) { FitCard(padding = PaddingValues(horizontal = 4.dp, vertical = 14.dp)) { MonthGrid(s, vm::openDay) } }
        when {
            start -> back()
            s.currentPlan == null && s.refreshing -> loadingPart()
            isMonth && hasContent -> monthParts(s, vm::showWeek)
            !isMonth && week != null -> weekParts(week, s, stands, hint, back.takeIf { s.isCurrent }, onOpenWorkout, onOpenPlan, onRecord, vm::showWeek)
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
                if (s.currentPlan != null && !isMonth) FitSecondaryButton(stringResource(Res.string.calendar_mode_month), { vm.setMode(CalendarMode.MONTH) }, Modifier.weight(1f).testTag(TestTags.MODE_MONTH))
                FitSecondaryButton(stringResource(Res.string.calendar_your_plans), onAllPlans, Modifier.weight(1f))
            }
        }
        if (s.currentPlan?.status == PlanStatus.ACTIVE && adviceState.news.currentBreak == null) part(key = "break", top = 8.dp) {
            FitTextButton(stringResource(Res.string.break_button), { takingBreak = true }, Modifier.fillMaxWidth().testTag(TestTags.BREAK_ASK), enabled = !adviceState.busy)
        }
    }

    street.firstOrNull { it.date.toString() == opened }?.let { d -> DaySheet(d, s, onOpenWorkout, onOpenActivity, onNewWorkout) { opened = null } }

    val plan = s.currentPlan
    if (takingBreak && plan != null) {
        val last = plan.raceDate?.minus(DatePeriod(days = 1)) ?: plan.endDate
        val first = maxOf(s.today, plan.startDate)
        if (first <= last) BreakSheet(s.today, first, last, advisor::startBreak) { takingBreak = false }
    }
}

/** From here on the race is news every day; before, it is on its plan. */
private const val RACE_DAYS = 14

/** The month, with the ways to those beside it. */
@Composable
private fun Pager(s: CalendarUiState, onPrevious: () -> Unit, onNext: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(TrainingFormat.monthTitle(s.month).resolve(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = FitColors.OnSky)
    PagerButtons(Res.string.calendar_previous_month, Res.string.calendar_next_month, onPrevious, onNext)
}

@Composable
private fun PagerButtons(previous: StringResource, next: StringResource, onPrevious: () -> Unit, onNext: () -> Unit) {
    val see = FitColors.Ground.copy(alpha = 0.34f)
    RoundButton(FitIcons.ChevronLeft, stringResource(previous), onPrevious, Modifier.testTag(TestTags.PREVIOUS_WEEK), container = see)
    RoundButton(FitIcons.ChevronRight, stringResource(next), onNext, Modifier.testTag(TestTags.NEXT_WEEK), container = see)
}

/** "14 of 34 km this week", and which week it is unless it is this one. A plan has weeks to go to. */
@Composable
private fun WeekWords(s: CalendarUiState, onPrevious: () -> Unit, onNext: () -> Unit) {
    val dates = Dates.longRange(s.weekStart, s.weekStart.plus(DatePeriod(days = 6))).resolve()
    val run = s.week?.let { weekLine(it, s.today, s.units) }?.resolve()
    val window = stringResource(if (s.units == UnitSystem.IMPERIAL) Res.string.plan_window_mile else Res.string.plan_window_km)
    val title = run ?: dates
    Column(Modifier.fillMaxWidth().testTag(TestTags.CALENDAR_WEEK).semantics(mergeDescendants = true) { }) {
        Text(title, style = headlineFor(title))
        if (run != null) SkyLineText(if (s.isThisWeek) window else dates)
    }
    if (s.currentPlan != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PagerButtons(Res.string.calendar_previous_week, Res.string.calendar_next_week, onPrevious, onNext)
    }
}

private fun LazyListScope.weekParts(
    week: CalendarWeek,
    s: CalendarUiState,
    stands: Boolean,
    hint: String?,
    /** What comes after today, on the week the page opens on. */
    after: (LazyListScope.() -> Unit)?,
    onOpenWorkout: (String) -> Unit,
    onOpenPlan: (String) -> Unit,
    onRecord: () -> Unit,
    onWeek: (LocalDate) -> Unit,
) {
    val plan = s.currentPlan ?: return
    val todays = if (week.days.any { it.date == s.today }) s.todays else emptyList()
    todays.firstOrNull()?.let { now -> part(key = "today", top = 4.dp) { TodayCard(now, s, hint, { onOpenWorkout(now.id) }, onRecord) } }
    if (todays.size > 1) part(key = "also", top = CARD_GAP) { RowsCard(todays.drop(1).map { w -> { AlsoRow(w, s.today, s.units) { onOpenWorkout(w.id) } } }) }
    after?.invoke(this)
    if (!stands) part(key = "starts", top = 12.dp) {
        Text(stringResource(Res.string.calendar_plan_starts, Dates.dayMonthLong(plan.startDate, s.today.year).resolve()), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
    }
    val ahead = upTheRoad(s)
    if (ahead.isNotEmpty()) part(key = "ahead", top = 22.dp) {
        SectionTitle(stringResource(Res.string.plan_up_the_road))
        UpTheRoad(ahead, s.today, onWeek)
    }
    part(key = "plan", top = 22.dp) { PlanCard(plan, week, s.today, onOpenPlan) }
    if (leavesOut(week.planned) || leavesOut(week.actual)) part(key = "incomplete", top = 10.dp) { SmallNote(stringResource(Res.string.calendar_totals_incomplete)) }
}

/** What today asks for, one tap from its start. */
@Composable
private fun TodayCard(w: PlannedWorkout, s: CalendarUiState, hint: String?, onOpen: () -> Unit, onRecord: () -> Unit) = FitCard(Modifier.testTag(TestTags.WORKOUT_CARD), onClick = onOpen) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.plan_today, w.title.resolve()), style = MaterialTheme.typography.titleMedium)
            workoutLine(w, s.units).resolve().takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted) }
        }
        if (TrainingFormat.state(w, s.today) != WorkoutState.PLANNED) DayStateMark(DayState.DONE.takeIf { TrainingFormat.state(w, s.today) == WorkoutState.DONE } ?: DayState.SKIPPED)
        else if (w.definition.sport in RecordSports) FitPrimaryButton(stringResource(Res.string.record_start), onRecord)
    }
    if (hint != null && TrainingFormat.state(w, s.today) == WorkoutState.PLANNED) Text(hint, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
}

/** What is on a day, or a workout to put there. */
@Composable
private fun DaySheet(d: StreetDay, s: CalendarUiState, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit, onNewWorkout: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    FitSheet(TrainingFormat.date(d.date, s.today.year).resolve(), onDismiss) { sheet ->
        DayThings(
            d.day ?: CalendarDay(d.date, emptyList(), emptyList(), false), s, s.week.matchedActivities(),
            { id -> sheet.close { onOpenWorkout(id) } }, { id -> sheet.close { onOpenActivity(id) } }, { on -> sheet.close { onNewWorkout(on) } },
        )
    }
}

/** An empty day before [plan]'s first. */
internal fun CalendarDay.beforeStart(plan: PlanSummary) = date < plan.startDate && workouts.isEmpty() && activities.isEmpty()

/** Which of the plan's weeks holds [monday], from 1, and how many there are. */
internal fun planWeek(plan: PlanSummary, monday: LocalDate): Pair<Int, Int> {
    val first = TrainingFormat.monday(plan.startDate)
    return first.daysUntil(monday) / 7 + 1 to first.daysUntil(TrainingFormat.monday(plan.endDate)) / 7 + 1
}

@Composable
private fun PlanCard(plan: PlanSummary, week: CalendarWeek, today: LocalDate, onOpenPlan: (String) -> Unit) {
    val title = TrainingFormat.planTitle(plan.goal, plan.focus).resolve()
    val ends = plan.raceDate?.let { uiText(Res.string.plan_race_on, Dates.dayMonthLong(it, today.year)) } ?: uiText(Res.string.calendar_plan_until, Dates.dayMonthLong(plan.endDate, today.year))
    val phase = week.phase?.takeIf { week.planId == plan.id }?.let { uiText(Res.string.calendar_phase, TrainingFormat.phase(it)) }
    val paused = if (plan.status == PlanStatus.PAUSED) uiText(Res.string.plan_paused_since_short, Dates.dayMonthLong(plan.pausedOn ?: today)) else null
    FitCard(onClick = { onOpenPlan(plan.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text((if (paused != null) listOf(paused) else listOfNotNull(ends, phase)).joinedBy(", ").resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

@Composable
internal fun DayRow(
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
        Column(Modifier.weight(1f)) { DayThings(day, s, matched, onOpenWorkout, onOpenActivity, onNewWorkout) }
    }
}

@Composable
private fun DayThings(day: CalendarDay, s: CalendarUiState, matched: Set<String>, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit, onNewWorkout: (LocalDate) -> Unit) {
    val others = day.activities.filter { it.id !in matched }
    day.workouts.forEach { w -> WorkoutRow(w, s.today, s.units) { onOpenWorkout(w.id) } }
    val plan = s.currentPlan
    others.forEach { a -> OtherRow(a, extra = plan != null && day.date >= plan.startDate, s.units) { onOpenActivity(a.id) } }
    if (day.workouts.isEmpty() && others.isEmpty()) EmptyDay(day, onAdd = if (day.date >= s.today) ({ onNewWorkout(day.date) }) else null)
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
            Text(w.title.resolve(), style = MaterialTheme.typography.titleMedium, color = if (undone) FitColors.Muted else FitColors.White)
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
    if (w.isStrength) return WorkoutWords.line(w, units)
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
        uiText(state, w.title)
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
    val plan = s.currentPlan
    val mondays = s.monthMondays.filterNot { m -> plan != null && s.weeks[m]?.days?.all { it.beforeStart(plan) } == true }
    val longest = s.monthMondays.maxOf { m -> s.weeks[m]?.let { maxOf(it.planned.seconds, it.actual.seconds) } ?: 0 }.coerceAtLeast(1)
    mondays.forEachIndexed { i, monday ->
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
