package io.fitplatform.shared.calendar

import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.shared.Dates
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.calendar_day_today
import io.fitplatform.shared.resources.move_to
import io.fitplatform.shared.resources.move_to_today
import io.fitplatform.shared.resources.move_to_tomorrow
import io.fitplatform.shared.resources.pick_day_has_workout
import io.fitplatform.shared.resources.pick_next_month
import io.fitplatform.shared.resources.pick_previous_month
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringResource

/** The days from [from] to [to] with a workout on them, as far as they are saved on this device. */
internal suspend fun TrainingRepository.busyDays(from: LocalDate, to: LocalDate): Set<LocalDate> =
    cachedCalendar(from, to)?.weeks.orEmpty().flatMap { it.days }.filter { it.workouts.isNotEmpty() }.map { it.date }.toSet()

/** A race is on its day; anything else can move. */
internal val PlannedWorkout.canMove: Boolean get() = kind != ScheduledWorkoutKind.RACE

/** "Move to Monday", what the button of the day picker says for a workout. */
@Composable
internal fun moveLabel(date: LocalDate, today: LocalDate): String = when (today.daysUntil(date)) {
    0 -> stringResource(Res.string.move_to_today)
    1 -> stringResource(Res.string.move_to_tomorrow)
    else -> stringResource(Res.string.move_to, Dates.comingWords(date, today).resolve())
}

/**
 * Picks a day between [min] and [max], a month at a time; weeks wholly before [min] are left out. Days that [busy]
 * names get a dot. The button says what it does with the day picked: [confirm].
 */
@Composable
internal fun DaySheet(
    title: String,
    initial: LocalDate,
    today: LocalDate,
    min: LocalDate?,
    max: LocalDate?,
    confirm: @Composable (LocalDate) -> String,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    busy: (suspend (LocalDate, LocalDate) -> Set<LocalDate>)? = null,
) {
    var picked by remember { mutableStateOf(initial) }
    var month by remember { mutableStateOf(TrainingFormat.firstOfMonth(initial)) }
    val mondays = TrainingFormat.monthMondays(month).filter { min == null || it.plus(DatePeriod(days = 6)) >= min }
    val dots by produceState(emptySet<LocalDate>(), month) {
        if (busy != null) value = busy(mondays.first(), mondays.last().plus(DatePeriod(days = 6)))
    }
    FitSheet(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitPrimaryButton(confirm(picked), { sheet.close { onPick(picked) } }, Modifier.weight(1f).testTag(TestTags.PICK_DAY))
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val before = min == null || TrainingFormat.firstOfMonth(min) < month
            val after = max == null || TrainingFormat.firstOfMonth(max) > month
            RoundButton(
                FitIcons.ChevronLeft, stringResource(Res.string.pick_previous_month), { month = month.minus(DatePeriod(months = 1)) },
                container = FitColors.Top, content = if (before) FitColors.White else FitColors.Field, enabled = before,
            )
            Text(TrainingFormat.monthTitle(month).resolve(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            RoundButton(
                FitIcons.ChevronRight, stringResource(Res.string.pick_next_month), { month = month.plus(DatePeriod(months = 1)) },
                container = FitColors.Top, content = if (after) FitColors.White else FitColors.Field, enabled = after,
            )
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            DayOfWeek.entries.forEach { d ->
                Text(
                    TrainingFormat.shortDayName(d).resolve(), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium, color = FitColors.Muted, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                )
            }
        }
        mondays.forEach { monday ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val date = monday.plus(DatePeriod(days = i))
                    PickDay(
                        date, today, picked == date, date in dots,
                        enabled = (min == null || date >= min) && (max == null || date <= max),
                        faded = date.month != month.month,
                        onClick = { picked = date },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickDay(date: LocalDate, today: LocalDate, picked: Boolean, dot: Boolean, enabled: Boolean, faded: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val name = Dates.fullDate(date, today.year).resolve().let { if (date == today) stringResource(Res.string.calendar_day_today, it) else it }
    val description = if (dot) stringResource(Res.string.pick_day_has_workout, name) else name
    Column(
        modifier.height(54.dp).clip(MaterialTheme.shapes.medium)
            .selectable(picked, enabled, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(40.dp).background(if (picked) FitColors.White else FitColors.Top, CircleShape), contentAlignment = Alignment.Center) {
            Text(
                date.day.toString(),
                Modifier.clearAndSetSemantics { },
                style = MaterialTheme.typography.titleMedium,
                color = when {
                    picked -> FitColors.OnAccent
                    !enabled -> FitColors.Ring
                    date == today -> FitColors.Accent
                    faded -> FitColors.Muted
                    else -> FitColors.White
                },
            )
        }
        Box(Modifier.padding(top = 3.dp).size(5.dp).background(if (dot) FitColors.Muted else FitColors.Top, CircleShape))
    }
}

/** Asks before something that can't be undone. */
@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Raised,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel), color = FitColors.White) } },
    )
}
