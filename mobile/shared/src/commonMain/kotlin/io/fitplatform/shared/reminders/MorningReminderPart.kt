package io.fitplatform.shared.reminders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.reminder_denied
import io.fitplatform.shared.resources.reminder_heading
import io.fitplatform.shared.resources.reminder_note
import io.fitplatform.shared.resources.reminder_off
import io.fitplatform.shared.resources.reminder_on
import io.fitplatform.shared.resources.reminder_remind_me
import io.fitplatform.shared.resources.reminder_time
import io.fitplatform.shared.resources.wheel_hours
import io.fitplatform.shared.resources.wheel_minutes
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Profile's "Morning reminder": on or off, and when. */
@Composable
internal fun MorningReminderPart(vm: ReminderViewModel = koinViewModel()) {
    val r by vm.state.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val ask = rememberAskToNotify { allowed ->
        denied = !allowed
        if (allowed) vm.setOn(true)
    }
    Column(Modifier.testTag(TestTags.PROFILE_REMINDER)) {
        SectionTitle(stringResource(Res.string.reminder_heading))
        RowsCard(
            listOfNotNull(
                {
                    FitRow(
                        stringResource(Res.string.reminder_remind_me),
                        trailing = {
                            FitSegments(
                                listOf(false to stringResource(Res.string.reminder_off), true to stringResource(Res.string.reminder_on)),
                                r.on, { on -> if (on) ask() else vm.setOn(false) }, Modifier.width(176.dp), container = FitColors.Raised,
                            )
                        },
                    )
                },
                if (r.on) ({ FitRow(stringResource(Res.string.reminder_time), value = clockText(r.minuteOfDay), onClick = { picking = true }) }) else null,
            ),
        )
        SmallNote(stringResource(if (denied) Res.string.reminder_denied else Res.string.reminder_note), Modifier.padding(top = 10.dp))
    }
    if (picking) TimeOfDaySheet(r.minuteOfDay, vm::setTime) { picking = false }
}

/** Hours and minutes on wheels, minutes in fives unless the time set is between them. */
@Composable
private fun TimeOfDaySheet(value: Int, onUse: (Int) -> Unit, onDismiss: () -> Unit) {
    var minute by remember { mutableIntStateOf(value) }
    val hours = remember { (0..23).toList() }
    val minutes = remember { ((0..55 step 5) + value % 60).distinct().sorted() }
    val shown = clockText(minute)
    FitSheet(
        title = stringResource(Res.string.reminder_time),
        subtitle = shown,
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet -> FitPrimaryButton(stringResource(Res.string.pick_use, shown), { sheet.close { onUse(minute) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE)) },
    ) {
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.wheel_hours), hours.map { "$it".padStart(2, '0') }, minute / 60, null, 56.dp) { minute = hours[it] * 60 + minute % 60 },
                WheelColumn(stringResource(Res.string.wheel_minutes), minutes.map { "$it".padStart(2, '0') }, minutes.indexOf(minute % 60).coerceAtLeast(0), null, 56.dp) {
                    minute = minute / 60 * 60 + minutes[it]
                },
            ),
        )
    }
}
