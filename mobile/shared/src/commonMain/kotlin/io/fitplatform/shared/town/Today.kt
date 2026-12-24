package io.fitplatform.shared.town

import io.fitplatform.shared.calendar.isStrength
import io.fitplatform.shared.resolve
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.streets.StreetRouteDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.GarminSendingState
import io.fitplatform.shared.calendar.SentToGarmin
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.title
import io.fitplatform.shared.calendar.workoutLine
import io.fitplatform.shared.home.HomeState
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.record.RecordSports
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.calendar_not_saved_title
import io.fitplatform.shared.resources.calendar_not_saved_week
import io.fitplatform.shared.resources.calendar_plan_starts
import io.fitplatform.shared.resources.calendar_run_may_match
import io.fitplatform.shared.resources.days_to_go
import io.fitplatform.shared.resources.garmin_send
import io.fitplatform.shared.resources.garmin_sent
import io.fitplatform.shared.resources.home_first_run
import io.fitplatform.shared.resources.home_make_plan
import io.fitplatform.shared.resources.home_next_run
import io.fitplatform.shared.resources.home_no_plan_text
import io.fitplatform.shared.resources.home_no_plan_title
import io.fitplatform.shared.resources.home_nothing_today_title
import io.fitplatform.shared.resources.home_rest_day_title
import io.fitplatform.shared.resources.home_start_run
import io.fitplatform.shared.resources.street_route_all_new
import io.fitplatform.shared.resources.street_route_new
import io.fitplatform.shared.resources.town_and_more
import io.fitplatform.shared.resources.town_just_run
import io.fitplatform.shared.resources.town_run_loop
import io.fitplatform.shared.resources.town_saves
import io.fitplatform.shared.resources.town_usual_run
import io.fitplatform.shared.Dates
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.daysUntil
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What today is about: its name, a line about it, and the page it leads to. */
private class OnToday(val title: String, val line: String?, val size: String? = null, val open: (() -> Unit)? = null)

@Composable
private fun onToday(tonight: Tonight, loop: LoopNow, s: HomeState, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit): OnToday {
    val route = (loop as? LoopNow.Found)?.route
    @Composable
    fun workout(w: PlannedWorkout, line: String?) = OnToday(
        w.title.resolve(), line ?: WorkoutWords.besideSize(w, s.units)?.resolve()?.replaceFirstChar { it.uppercase() }, WorkoutWords.size(w, s.units)?.resolve(),
    ) { onOpenWorkout(w.id) }
    return when (tonight) {
        is Tonight.Loop -> tonight.workout?.let { workout(it, route?.let { r -> about(r, s) }) }
            ?: OnToday(stringResource(Res.string.town_usual_run), route?.let { about(it, s) }, ActivityFormat.distanceShort((route?.meters ?: tonight.meters).toDouble(), s.units).resolve())
        is Tonight.Go -> tonight.workout?.let { workout(it, null) } ?: OnToday(stringResource(Res.string.town_usual_run), null)
        Tonight.Ran -> s.done?.let { d -> OnToday(d.title.resolve(), workoutLine(d, s.units).resolve()) { onOpenWorkout(d.id) } }
            ?: s.runs.first().let { r -> OnToday(r.name, ActivityFormat.lineWithSize(r, s.units).resolve()) { onOpenActivity(r.id) } }
        Tonight.First -> OnToday(stringResource(Res.string.home_no_plan_title), stringResource(Res.string.home_no_plan_text))
        Tonight.Unknown, Tonight.Unread -> OnToday(stringResource(Res.string.calendar_not_saved_title), stringResource(Res.string.calendar_not_saved_week))
        Tonight.Quiet -> {
            val start = s.currentPlan?.startDate?.takeIf { it > s.today }
            val next = s.next?.let { stringResource(Res.string.home_next_run, Dates.comingWords(it.scheduledOn, s.today).resolve(), WorkoutWords.nameAndSize(it, s.units).resolve()) }
            when {
                start != null -> s.today.daysUntil(start).let { OnToday(pluralStringResource(Res.plurals.days_to_go, it, it), stringResource(Res.string.calendar_plan_starts, Dates.dayMonthLong(start, s.today.year).resolve())) }
                s.todayDay?.restDay == true -> OnToday(stringResource(Res.string.home_rest_day_title), next)
                else -> OnToday(stringResource(Res.string.home_nothing_today_title), next)
            }
        }
    }
}

/** The streets the loop saves by name, or how much of it is new; null when it does neither. */
@Composable
private fun about(r: StreetRouteDto, s: HomeState): String? = when {
    r.saves.isNotEmpty() -> {
        val names = r.saves.take(NAMED).joinToString(", ")
        val more = r.saves.size - NAMED
        stringResource(Res.string.town_saves, if (more > 0) stringResource(Res.string.town_and_more, names, more) else names)
    }
    r.newM <= 0 -> null
    r.newM >= r.meters * 0.98 -> stringResource(Res.string.street_route_all_new)
    else -> stringResource(Res.string.street_route_new, ActivityFormat.distanceShort(r.newM.toDouble(), s.units).resolve())
}

private const val NAMED = 3

/** Today in letters to read at a glance, and what to do about it. */
@Composable
internal fun TodayCard(tonight: Tonight, loop: LoopNow, s: HomeState, hint: String?, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit, actions: @Composable () -> Unit) {
    val today = onToday(tonight, loop, s, onOpenWorkout, onOpenActivity)
    val open = today.open
    FitCard(Modifier.testTag(TestTags.HOME_TODAY)) {
        Column(Modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(today.title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                if (today.size != null) Text(today.size, Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
            }
            if (today.line != null) Text(today.line, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
        }
        // The space above belongs to what there is to do: none without it.
        Layout(actions) { measurables, constraints ->
            val placed = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
            val high = placed.sumOf { it.height }
            layout(constraints.maxWidth, if (high == 0) 0 else high + 14.dp.roundToPx()) {
                var y = 14.dp.roundToPx()
                placed.forEach { it.place(0, y); y += it.height }
            }
        }
        if (hint != null && s.toDo != null) SmallNote(hint, Modifier.padding(top = 12.dp).testTag(TestTags.HOME_HINT))
    }
}

/** The one button for today; "Just run" always beside it. */
@Composable
internal fun TodayActions(
    tonight: Tonight,
    loop: LoopNow,
    s: HomeState,
    garmin: GarminSendingState,
    onLoop: () -> Unit,
    onRun: () -> Unit,
    onNewPlan: () -> Unit,
    onOpenWorkout: (String) -> Unit,
    onSend: (PlannedWorkout) -> Unit,
    onSetUpWatch: () -> Unit,
    onRetry: () -> Unit,
) {
    val wide = Modifier.fillMaxWidth()
    val below = wide.padding(top = 8.dp)
    @Composable
    fun start() = FitPrimaryButton(stringResource(Res.string.home_start_run), onRun, wide.testTag(TestTags.START_WORKOUT))
    @Composable
    fun justRun(modifier: Modifier) = FitSecondaryButton(stringResource(Res.string.town_just_run), onRun, modifier.testTag(TestTags.JUST_RUN), container = FitColors.Lifted)
    when (tonight) {
        is Tonight.Loop -> if (loop == LoopNow.None) start() else {
            FitPrimaryButton(stringResource(Res.string.town_run_loop), onLoop, wide.testTag(TestTags.RUN_LOOP), loading = loop == LoopNow.Looking)
            justRun(below)
        }
        // What the phone can't record is done without it.
        is Tonight.Go -> if (tonight.workout == null || tonight.workout.definition.sport in RecordSports) start()
        Tonight.First -> {
            FitPrimaryButton(stringResource(Res.string.home_first_run), onRun, wide.testTag(TestTags.JUST_RUN))
            FitSecondaryButton(stringResource(Res.string.home_make_plan), onNewPlan, below, container = FitColors.Lifted)
        }
        Tonight.Unread -> {
            FitPrimaryButton(stringResource(Res.string.action_try_again), onRetry, wide)
            justRun(below)
        }
        Tonight.Quiet, Tonight.Ran -> justRun(wide)
        Tonight.Unknown -> Unit
    }
    val toDo = s.toDo ?: return
    if (garmin.canSend(toDo, s.today)) {
        if (!garmin.sent(toDo)) FitSecondaryButton(stringResource(Res.string.garmin_send), { onSend(toDo) }, below, loading = garmin.busy, container = FitColors.Lifted)
        else if (garmin.blocked) SentToGarmin(garmin, null, onSetUpWatch, below)
        else SmallNote(stringResource(Res.string.garmin_sent), below.testTag(TestTags.GARMIN_SENT))
    }
    if (toDo.suggestedActivityId != null) FitRow(stringResource(Res.string.calendar_run_may_match), below, onClick = { onOpenWorkout(toDo.id) })
}

/** Whatever else the day holds. */
@Composable
internal fun AlsoToday(s: HomeState, onOpenWorkout: (String) -> Unit, onOpenActivity: (String) -> Unit) {
    val main = s.toDo ?: s.done
    val workouts = s.todayDay?.workouts.orEmpty().filter { it != main }
    val runs = if (main == null) s.runs.drop(1) else s.runs
    if (workouts.isEmpty() && runs.isEmpty()) return
    RowsCard(
        workouts.map<PlannedWorkout, @Composable () -> Unit> { w ->
            {
                FitRow(
                    w.title.resolve(),
                    remark = listOfNotNull(TrainingFormat.stateLabel(TrainingFormat.state(w, s.today)).takeUnless { w.isStrength && w.status == ScheduledWorkoutStatus.PLANNED }, workoutLine(w, s.units)).joinedBy(", ").resolve(),
                    onClick = { onOpenWorkout(w.id) },
                )
            }
        } + runs.map<ActivitySummary, @Composable () -> Unit> { a -> { FitRow(a.name, remark = ActivityFormat.lineWithSize(a, s.units).resolve(), onClick = { onOpenActivity(a.id) }) } },
        Modifier.padding(top = CARD_GAP),
    )
}
