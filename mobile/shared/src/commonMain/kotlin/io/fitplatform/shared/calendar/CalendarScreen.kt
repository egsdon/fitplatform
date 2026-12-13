package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.PlanSummary
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Volume
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun CalendarScreen(
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenPlan: (String) -> Unit,
    onNewPlan: () -> Unit,
    onAllPlans: () -> Unit,
) {
    val vm = koinViewModel<CalendarViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Fetch whenever the tab comes back, so changes made on a workout's page or another device show.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    val week = s.week
    val end = s.weekStart.plus(DatePeriod(days = 6))
    val subtitle = TrainingFormat.range(s.weekStart, end) + if (s.isThisWeek) " · This week" else ""

    PullToRefreshBox(isRefreshing = s.refreshing && week != null, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        TabPage(
            title = "Calendar",
            subtitle = subtitle,
            scrollable = false,
            actions = {
                if (!s.isThisWeek) TextButton(onClick = vm::thisWeek) { Text("Today") }
                IconButton(onClick = vm::previousWeek, modifier = Modifier.testTag(TestTags.PREVIOUS_WEEK)) {
                    Icon(FitIcons.ChevronLeft, contentDescription = "Previous week")
                }
                IconButton(onClick = vm::nextWeek, modifier = Modifier.testTag(TestTags.NEXT_WEEK)) {
                    Icon(FitIcons.ChevronRight, contentDescription = "Next week")
                }
            },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                s.message?.let { text ->
                    item(key = "message") {
                        Column {
                            MessageBanner(text, isError = s.messageIsError)
                            TextButton(onClick = vm::dismissMessage, modifier = Modifier.align(Alignment.End)) { Text("Dismiss") }
                        }
                    }
                }
                item(key = "plan") { PlanCard(s.currentPlan, week, onOpenPlan, onNewPlan, onAllPlans) }
                when {
                    week != null -> {
                        item(key = "volume") { WeekVolume(week, s.units) }
                        // A run matched to a workout shows on the workout, not again on its own.
                        val matched = week.days.flatMap { d -> d.workouts.mapNotNull { it.completedActivityId } }.toSet()
                        items(week.days, key = { it.date.toString() }) { day ->
                            DayRow(day, s.today, s.units, matched, onOpenWorkout, onOpenActivity)
                        }
                    }
                    !s.loaded || s.refreshing -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                    else -> item(key = "unavailable") {
                        EmptyState(
                            icon = FitIcons.Calendar,
                            title = "Not saved on this device",
                            message = "This week hasn't been opened here before, so it needs a connection.",
                            action = { FitPrimaryButton(text = "Try again", onClick = vm::refresh) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanCard(
    plan: PlanSummary?,
    week: CalendarWeek?,
    onOpenPlan: (String) -> Unit,
    onNewPlan: () -> Unit,
    onAllPlans: () -> Unit,
) {
    if (plan == null) {
        FitCard {
            Text("No training plan", style = MaterialTheme.typography.titleMedium)
            Text(
                "Get a running plan for a race or for general fitness, built from your recent runs. It starts as a draft " +
                    "you review; nothing goes on the calendar until you approve it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FitSecondaryButton(text = "Create a plan", onClick = onNewPlan, icon = FitIcons.Plus, modifier = Modifier.testTag(TestTags.NEW_PLAN))
                TextButton(onClick = onAllPlans) { Text("Your plans") }
            }
        }
        return
    }
    FitCard(onClick = { onOpenPlan(plan.id) }) {
        Text(TrainingFormat.planTitle(plan.goal), style = MaterialTheme.typography.titleMedium)
        val parts = buildList {
            add(TrainingFormat.planStatus(plan.status))
            plan.raceDate?.let { add("Race ${TrainingFormat.date(it)}") } ?: add("Until ${TrainingFormat.date(plan.endDate)}")
            if (week?.planId == plan.id) week.phase?.let { add("${TrainingFormat.phase(it)} phase") }
        }
        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (plan.status == PlanStatus.PAUSED) {
            Text(
                "Paused since ${plan.pausedOn?.let { TrainingFormat.date(it) } ?: "recently"}. Open the plan to resume it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // Past plans and drafts, which the card itself does not lead to.
        TextButton(onClick = onAllPlans, modifier = Modifier.padding(top = 4.dp), contentPadding = PaddingValues(0.dp)) { Text("Your plans") }
    }
}

/** Planned (an estimate) against done (measured), for running. */
@Composable
private fun WeekVolume(week: CalendarWeek, units: UnitSystem) {
    val hasPlan = week.planned.seconds > 0 || week.days.any { it.workouts.isNotEmpty() }
    FitCard(Modifier.testTag(TestTags.CALENDAR_WEEK)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (hasPlan) {
                VolumeColumn("Planned (estimate)", week.planned, units, Modifier.weight(1f))
            }
            VolumeColumn("Running done", week.actual, units, Modifier.weight(1f))
        }
        if (hasPlan && week.planned.seconds > 0) {
            LinearProgressIndicator(
                progress = { (week.actual.seconds.toFloat() / week.planned.seconds).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        if (!week.planned.complete || !week.actual.complete) {
            Text(
                "Some workouts or runs have no time or distance, so the totals leave them out.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun VolumeColumn(label: String, volume: Volume, units: UnitSystem, modifier: Modifier) {
    Column(modifier) {
        Text(TrainingFormat.volumeTime(volume) ?: "Time unknown", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(TrainingFormat.volumeDistance(volume, units) ?: "Distance unknown", style = MaterialTheme.typography.bodyMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DayRow(
    day: CalendarDay,
    today: LocalDate,
    units: UnitSystem,
    matched: Set<String>,
    onOpenWorkout: (String) -> Unit,
    onOpenActivity: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().testTag(TestTags.CALENDAR_DAY), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DateBadge(day.date, isToday = day.date == today)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val runs = day.activities.filter { it.id !in matched }
            day.workouts.forEach { w -> WorkoutCard(w, today, units, onClick = { onOpenWorkout(w.id) }) }
            runs.forEach { a -> ActivityRow(a, units, onClick = { onOpenActivity(a.id) }) }
            if (day.workouts.isEmpty() && runs.isEmpty()) {
                Text(
                    if (day.restDay) "Rest day" else "Nothing planned",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun DateBadge(date: LocalDate, isToday: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.width(44.dp).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            TrainingFormat.shortDayName(date.dayOfWeek),
            style = MaterialTheme.typography.labelMedium,
            color = if (isToday) colors.primary else colors.onSurfaceVariant,
        )
        Box(
            Modifier.size(34.dp).background(if (isToday) colors.primary else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                date.day.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isToday) colors.onPrimary else colors.onSurface,
            )
        }
    }
}

@Composable
private fun WorkoutCard(w: PlannedWorkout, today: LocalDate, units: UnitSystem, onClick: () -> Unit) {
    val state = TrainingFormat.state(w, today)
    val colors = MaterialTheme.colorScheme
    val faded = state == WorkoutState.SKIPPED || state == WorkoutState.MISSED
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(TestTags.WORKOUT_CARD),
        shape = MaterialTheme.shapes.medium,
        color = if (state == WorkoutState.DONE) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (state == WorkoutState.DONE) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    w.definition.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    color = if (faded) colors.onSurfaceVariant else Color.Unspecified,
                )
                StatePill(state)
            }
            Text(
                workoutLine(w, units),
                style = MaterialTheme.typography.bodySmall,
                color = if (state == WorkoutState.DONE) colors.onPrimaryContainer else colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (w.suggestedActivityId != null && state != WorkoutState.DONE) {
                Text(
                    "A run may match this workout. Tap to check.",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** For a done workout how it went (measured); otherwise its size, marked as an estimate. */
internal fun workoutLine(w: PlannedWorkout, units: UnitSystem): String {
    val c = w.compliance
    if (c != null) {
        return buildList {
            c.durationSeconds?.let { add(ActivityFormat.duration(it) ?: "") }
            c.distanceMeters?.let { add(TrainingFormat.distance(it, units)) }
            c.stepsCompleted?.let { if (c.stepsPlanned > 1) add("$it of ${c.stepsPlanned} steps") }
            c.inTargetPercent?.let { add("$it % on target") }
        }.filter { it.isNotEmpty() }.joinToString(" · ")
    }
    val size = listOfNotNull(
        w.estimate.durationSeconds?.let { TrainingFormat.hoursMinutes(it) },
        w.estimate.distanceMeters?.let { TrainingFormat.distance(it, units) },
    )
    val role = TrainingFormat.roleUnlessNamed(w)
    return listOfNotNull(role, size.takeIf { it.isNotEmpty() }?.let { "about " + it.joinToString(" · ") }).joinToString(" · ")
}

@Composable
internal fun StatePill(state: WorkoutState) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg) = when (state) {
        WorkoutState.DONE -> colors.primary to colors.onPrimary
        WorkoutState.PLANNED -> colors.secondaryContainer to colors.onSecondaryContainer
        WorkoutState.SKIPPED -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        WorkoutState.MISSED -> colors.errorContainer to colors.onErrorContainer
    }
    Row(
        Modifier.background(bg, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state == WorkoutState.DONE) {
            Icon(FitIcons.Check, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(TrainingFormat.stateLabel(state), style = MaterialTheme.typography.labelSmall, color = fg)
    }
}

@Composable
private fun ActivityRow(a: ActivitySummary, units: UnitSystem, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(FitIcons.Activity, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(activityLine(a, units), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun activityLine(a: ActivitySummary, units: UnitSystem): String = listOfNotNull(
    ActivityFormat.sportLabel(a.sport),
    ActivityFormat.distance(a.distanceM, units),
    ActivityFormat.duration(a.movingS ?: a.elapsedS),
).joinToString(" · ")
