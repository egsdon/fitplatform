package io.fitplatform.shared.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import io.fitplatform.designsystem.SectionHeader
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
import kotlinx.datetime.DayOfWeek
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
    onNewWorkout: (LocalDate) -> Unit,
) {
    val vm = koinViewModel<CalendarViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Fetch whenever the tab comes back, so changes made on a workout's page or another device show.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    val week = s.week
    val isMonth = s.mode == CalendarMode.MONTH
    val subtitle = if (isMonth) {
        TrainingFormat.monthTitle(s.month) + if (s.isThisMonth) " · This month" else ""
    } else {
        TrainingFormat.range(s.weekStart, s.weekStart.plus(DatePeriod(days = 6))) + if (s.isThisWeek) " · This week" else ""
    }
    val unit = if (isMonth) "month" else "week"
    val hasContent = if (isMonth) s.monthMondays.any { it in s.weeks } else week != null

    PullToRefreshBox(isRefreshing = s.refreshing && hasContent, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        TabPage(
            title = "Calendar",
            subtitle = subtitle,
            scrollable = false,
            actions = {
                if (!s.isCurrent) TextButton(onClick = vm::current) { Text("Today") }
                IconButton(onClick = vm::previous, modifier = Modifier.testTag(TestTags.PREVIOUS_WEEK)) {
                    Icon(FitIcons.ChevronLeft, contentDescription = "Previous $unit")
                }
                IconButton(onClick = vm::next, modifier = Modifier.testTag(TestTags.NEXT_WEEK)) {
                    Icon(FitIcons.ChevronRight, contentDescription = "Next $unit")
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
                item(key = "mode") { ModeSwitch(s.mode, vm::setMode) }
                // In a month, the plan card speaks of this week.
                val planWeek = if (isMonth) s.weeks[TrainingFormat.monday(s.today)] else week
                item(key = "plan") { PlanCard(s.currentPlan, planWeek, onOpenPlan, onNewPlan, onAllPlans) }
                when {
                    isMonth && hasContent -> {
                        item(key = "month") { MonthGrid(s, vm::openDay) }
                        item(key = "month-weeks") { MonthWeeks(s, vm::showWeek) }
                    }
                    !isMonth && week != null -> {
                        item(key = "volume") { WeekVolume(week, s.units) }
                        // A run matched to a workout shows on the workout, not again on its own.
                        val matched = week.days.flatMap { d -> d.workouts.mapNotNull { it.completedActivityId } }.toSet()
                        items(week.days, key = { it.date.toString() }) { day ->
                            DayRow(day, s.today, s.units, matched, onOpenWorkout, onOpenActivity)
                        }
                        // Workouts go on today or later: on this week's today, or a later week's Monday.
                        val weekEnd = s.weekStart.plus(DatePeriod(days = 6))
                        if (weekEnd >= s.today) {
                            item(key = "add-workout") {
                                FitSecondaryButton(
                                    text = "Add a workout",
                                    onClick = { onNewWorkout(maxOf(s.weekStart, s.today)) },
                                    icon = FitIcons.Plus,
                                    modifier = Modifier.testTag(TestTags.ADD_WORKOUT),
                                )
                            }
                        }
                    }
                    !s.loaded || s.refreshing -> item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                    else -> item(key = "unavailable") {
                        EmptyState(
                            icon = FitIcons.Calendar,
                            title = "Not saved on this device",
                            message = "This $unit hasn't been opened here before, so it needs a connection.",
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
internal fun WeekVolume(week: CalendarWeek, units: UnitSystem, modifier: Modifier = Modifier.testTag(TestTags.CALENDAR_WEEK)) {
    val hasPlan = week.planned.seconds > 0 || week.days.any { it.workouts.isNotEmpty() }
    FitCard(modifier) {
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
internal fun WorkoutCard(w: PlannedWorkout, today: LocalDate, units: UnitSystem, onClick: () -> Unit) {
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
internal fun ActivityRow(a: ActivitySummary, units: UnitSystem, onClick: () -> Unit) {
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

@Composable
private fun ModeSwitch(mode: CalendarMode, onMode: (CalendarMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        CalendarMode.entries.forEachIndexed { i, m ->
            SegmentedButton(
                selected = mode == m,
                onClick = { onMode(m) },
                shape = SegmentedButtonDefaults.itemShape(i, CalendarMode.entries.size),
                modifier = Modifier.testTag(if (m == CalendarMode.WEEK) TestTags.MODE_WEEK else TestTags.MODE_MONTH),
                label = { Text(if (m == CalendarMode.WEEK) "Week" else "Month") },
            )
        }
    }
}

/** What a day of the month shows: one mark per workout, by its state, and one per run not matched to a workout. */
internal enum class DayMark(val label: String) { DONE("Done"), PLANNED("Planned"), MISSED("Missed"), SKIPPED("Skipped"), ACTIVITY("Activity") }

internal fun dayMarks(day: CalendarDay, today: LocalDate, matched: Set<String>): List<DayMark> =
    day.workouts.map {
        when (TrainingFormat.state(it, today)) {
            WorkoutState.DONE -> DayMark.DONE
            WorkoutState.PLANNED -> DayMark.PLANNED
            WorkoutState.MISSED -> DayMark.MISSED
            WorkoutState.SKIPPED -> DayMark.SKIPPED
        }
    } + day.activities.filter { it.id !in matched }.map { DayMark.ACTIVITY }

/** A day of the month for screen readers, which do not see its marks: "Tue 15 Dec: Long run, planned. Evening Run". */
internal fun dayDescription(date: LocalDate, day: CalendarDay?, today: LocalDate, matched: Set<String>): String {
    val head = TrainingFormat.date(date, today.year) + if (date == today) ", today" else ""
    if (day == null) return head
    val parts = day.workouts.map { "${it.definition.name}, ${TrainingFormat.stateLabel(TrainingFormat.state(it, today)).lowercase()}" } +
        day.activities.filter { it.id !in matched }.map { it.name }
    val body = when {
        parts.isNotEmpty() -> parts.joinToString(". ")
        day.restDay -> "Rest day"
        else -> "Nothing planned"
    }
    return "$head: $body"
}

/** A week in the month's list: done against planned, or only planned for a week still to come. */
internal fun weekLine(week: CalendarWeek?, monday: LocalDate, today: LocalDate): String {
    if (week == null) return "Not saved here"
    val hasPlan = week.planned.seconds > 0 || week.days.any { it.workouts.isNotEmpty() }
    val planned = TrainingFormat.volumeTime(week.planned)
    val done = TrainingFormat.volumeTime(week.actual)
    return when {
        monday > TrainingFormat.monday(today) -> when {
            !hasPlan -> "Nothing planned"
            planned == null -> "Planned, time unknown"
            else -> "about $planned planned"
        }
        hasPlan -> "${done ?: "time unknown"} of about ${planned ?: "an unknown time"}"
        done == null -> "Time unknown"
        week.actual.seconds == 0 -> "No running"
        else -> "$done run"
    }
}

@Composable
private fun MonthGrid(s: CalendarUiState, onOpenDay: (LocalDate) -> Unit) {
    FitCard(Modifier.testTag(TestTags.CALENDAR_MONTH)) {
        // Day initials: each cell says its own day to screen readers.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            DayOfWeek.entries.forEach { d ->
                Text(
                    TrainingFormat.shortDayName(d).take(1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        s.monthMondays.forEach { monday ->
            val week = s.weeks[monday]
            // As in the week: a run matched to a workout shows on the workout.
            val matched = week?.days.orEmpty().flatMap { d -> d.workouts.mapNotNull { it.completedActivityId } }.toSet()
            // A tap anywhere in a week opens it, so the week is the tap target: a day is a seventh of the width, short of
            // the 48dp a target needs on narrower phones. Screen readers read the row as its days, one after another.
            Row(
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = "Open the week", role = Role.Button) { onOpenDay(monday) },
            ) {
                (0 until 7).forEach { i ->
                    val date = monday.plus(DatePeriod(days = i))
                    DayCell(
                        date = date,
                        day = week?.days?.firstOrNull { it.date == date },
                        inMonth = date.month == s.month.month,
                        today = s.today,
                        matched = matched,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        FlowRow(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            DayMark.entries.forEach { mark ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Mark(mark)
                    Text(
                        mark.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    day: CalendarDay?,
    inMonth: Boolean,
    today: LocalDate,
    matched: Set<String>,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isToday = date == today
    val marks = day?.let { dayMarks(it, today, matched) }.orEmpty()
    val description = dayDescription(date, day, today, matched)
    Column(
        modifier
            .clearAndSetSemantics { contentDescription = description }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(28.dp).background(if (isToday) colors.primary else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                date.day.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isToday) FontWeight.Bold else null,
                color = when {
                    isToday -> colors.onPrimary
                    inMonth -> colors.onSurface
                    else -> colors.onSurfaceVariant.copy(alpha = 0.6f)
                },
            )
        }
        Row(
            Modifier.padding(top = 4.dp).height(8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            marks.take(MAX_MARKS).forEach { Mark(it) }
            if (marks.size > MAX_MARKS) {
                Text("+", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

private const val MAX_MARKS = 3

/** Shapes as well as colours: filled is done, a ring is still to do (red once missed), a dash skipped, a square a run. */
@Composable
private fun Mark(mark: DayMark) {
    val c = MaterialTheme.colorScheme
    val dot = Modifier.size(7.dp)
    when (mark) {
        DayMark.DONE -> Box(dot.background(c.primary, CircleShape))
        DayMark.PLANNED -> Box(dot.border(1.5.dp, c.primary, CircleShape))
        DayMark.MISSED -> Box(dot.border(1.5.dp, c.error, CircleShape))
        DayMark.SKIPPED -> Box(Modifier.size(width = 7.dp, height = 2.dp).background(c.outline))
        DayMark.ACTIVITY -> Box(Modifier.size(6.dp).background(c.tertiary, RoundedCornerShape(1.dp)))
    }
}

@Composable
private fun MonthWeeks(s: CalendarUiState, onOpenWeek: (LocalDate) -> Unit) {
    FitCard {
        SectionHeader("Weeks")
        s.monthMondays.forEach { monday ->
            val week = s.weeks[monday]
            // At least 48dp tall, the size of a tap target: a week with no note is a single line.
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = "Open the week", role = Role.Button) { onOpenWeek(monday) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(TrainingFormat.range(monday, monday.plus(DatePeriod(days = 6))), style = MaterialTheme.typography.bodyMedium)
                    val note = listOfNotNull(
                        week?.phase?.let { "${TrainingFormat.phase(it)} phase" },
                        "This week".takeIf { monday == TrainingFormat.monday(s.today) },
                    )
                    if (note.isNotEmpty()) {
                        Text(note.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    weekLine(week, monday, s.today),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
                Icon(FitIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}
