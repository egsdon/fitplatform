package io.fitplatform.shared.reminders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import io.fitplatform.designsystem.FitCard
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
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.RunNewsSettings
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.notify_rival
import io.fitplatform.shared.resources.notify_rival_name
import io.fitplatform.shared.resources.notify_rival_text
import io.fitplatform.shared.resources.notify_skipped
import io.fitplatform.shared.resources.notify_skipped_text
import io.fitplatform.shared.resources.notify_streets
import io.fitplatform.shared.resources.notify_streets_name
import io.fitplatform.shared.resources.notify_streets_text
import io.fitplatform.shared.resources.notify_style_funny
import io.fitplatform.shared.resources.notify_style_plain
import io.fitplatform.shared.resources.notify_style_plain_text
import io.fitplatform.shared.resources.notify_style_roast
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.reminder_denied
import io.fitplatform.shared.resources.reminder_heading
import io.fitplatform.shared.resources.reminder_note
import io.fitplatform.shared.resources.reminder_off
import io.fitplatform.shared.resources.reminder_on
import io.fitplatform.shared.resources.notify_after_run
import io.fitplatform.shared.resources.notify_after_run_text
import io.fitplatform.shared.resources.notify_run_days
import io.fitplatform.shared.resources.notify_run_days_text
import io.fitplatform.shared.resources.notify_weekly
import io.fitplatform.shared.resources.notify_weekly_text
import io.fitplatform.shared.resources.reminder_time
import io.fitplatform.shared.resources.wheel_hours
import io.fitplatform.shared.resources.wheel_minutes
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Profile's notifications: run days (and when), after a run, and Monday's recap. Each asks the phone first. */
@Composable
internal fun MorningReminderPart(vm: ReminderViewModel = koinViewModel()) {
    val r by vm.state.collectAsStateWithLifecycle()
    val news by vm.news.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    // What to turn on once the phone allows it.
    var asking by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberAskToNotify { allowed ->
        denied = !allowed
        if (allowed) asking?.invoke()
        asking = null
    }
    val onOff = listOf(false to stringResource(Res.string.reminder_off), true to stringResource(Res.string.reminder_on))
    fun toggle(on: Boolean, turnOn: () -> Unit, turnOff: () -> Unit) = if (on) { asking = turnOn; ask() } else turnOff()
    Column(Modifier.testTag(TestTags.PROFILE_REMINDER)) {
        SectionTitle(stringResource(Res.string.reminder_heading))
        RowsCard(
            listOfNotNull(
                {
                    FitRow(
                        stringResource(Res.string.notify_run_days),
                        remark = stringResource(Res.string.notify_run_days_text),
                        trailing = {
                            FitSegments(
                                onOff, r.on, { on -> toggle(on, { vm.setOn(true) }, { vm.setOn(false) }) },
                                Modifier.width(SWITCH_WIDTH).testTag(TestTags.NOTIFY_RUN_DAYS), container = FitColors.Raised,
                            )
                        },
                    )
                },
                if (r.on) ({ FitRow(stringResource(Res.string.reminder_time), value = clockText(r.minuteOfDay), onClick = { picking = true }) }) else null,
                {
                    FitRow(
                        stringResource(Res.string.notify_skipped),
                        remark = stringResource(Res.string.notify_skipped_text),
                        trailing = {
                            FitSegments(
                                onOff, news.skipped, { on -> toggle(on, { vm.setSkipped(true) }, { vm.setSkipped(false) }) },
                                Modifier.width(SWITCH_WIDTH).testTag(TestTags.NOTIFY_SKIPPED), container = FitColors.Raised,
                            )
                        },
                    )
                },
                {
                    FitRow(
                        stringResource(Res.string.notify_after_run),
                        remark = stringResource(Res.string.notify_after_run_text),
                        trailing = {
                            FitSegments(
                                onOff, news.afterRun, { on -> toggle(on, { vm.setAfterRun(true) }, { vm.setAfterRun(false) }) },
                                Modifier.width(SWITCH_WIDTH).testTag(TestTags.NOTIFY_AFTER_RUN), container = FitColors.Raised,
                            )
                        },
                    )
                },
                {
                    FitRow(
                        stringResource(Res.string.notify_weekly),
                        remark = stringResource(Res.string.notify_weekly_text),
                        trailing = {
                            FitSegments(
                                onOff, news.weekly, { on -> toggle(on, { vm.setWeekly(true) }, { vm.setWeekly(false) }) },
                                Modifier.width(SWITCH_WIDTH).testTag(TestTags.NOTIFY_WEEKLY), container = FitColors.Raised,
                            )
                        },
                    )
                },
                {
                    FitRow(
                        stringResource(Res.string.notify_rival),
                        remark = stringResource(Res.string.notify_rival_text),
                        trailing = {
                            FitSegments(
                                onOff, news.rival, { on -> toggle(on, { vm.setRival(true) }, { vm.setRival(false) }) },
                                Modifier.width(SWITCH_WIDTH).testTag(TestTags.NOTIFY_RIVAL), container = FitColors.Raised,
                            )
                        },
                    )
                },
                {
                    FitRow(
                        stringResource(Res.string.notify_streets),
                        remark = stringResource(Res.string.notify_streets_text),
                        trailing = {
                            FitSegments(
                                onOff, news.streets, { on -> toggle(on, { vm.setStreets(true) }, { vm.setStreets(false) }) },
                                Modifier.width(SWITCH_WIDTH).testTag(TestTags.NOTIFY_STREETS), container = FitColors.Raised,
                            )
                        },
                    )
                },
            ),
        )
        val styles = listOf(
            NoteStyle.PLAIN to stringResource(Res.string.notify_style_plain),
            NoteStyle.FUNNY to stringResource(Res.string.notify_style_funny),
            NoteStyle.ROAST to stringResource(Res.string.notify_style_roast),
        )
        if (r.on || news.afterRun || news.weekly || news.skipped || news.rival) FitCard(Modifier.padding(top = 10.dp)) {
            FitSegments(styles, news.style, vm::setStyle, Modifier.fillMaxWidth().testTag(TestTags.NOTIFY_STYLE), container = FitColors.Raised)
            // How that sounds.
            Text(Jokes.morning(news.style, SAMPLE)?.resolve() ?: stringResource(Res.string.notify_style_plain_text), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
        SmallNote(stringResource(if (denied) Res.string.reminder_denied else Res.string.reminder_note), Modifier.padding(top = 10.dp))
    }
    if (picking) TimeOfDaySheet(r.minuteOfDay, vm::setTime) { picking = false }
}

/** Switches the note about the rival on or off, beside the week against them. */
@Composable
internal fun RivalNoteRow(name: String, modifier: Modifier = Modifier, vm: ReminderViewModel = koinViewModel()) =
    NoteRow(stringResource(Res.string.notify_rival_name, name), { it.rival }, vm::setRival, TestTags.NOTIFY_RIVAL, modifier, vm)

/** Switches the note about a street taken on or off, beside those who can take them. */
@Composable
internal fun StreetNoteRow(modifier: Modifier = Modifier, vm: ReminderViewModel = koinViewModel()) =
    NoteRow(stringResource(Res.string.notify_streets_name), { it.streets }, vm::setStreets, TestTags.NOTIFY_STREETS, modifier, vm)

@Composable
private fun NoteRow(title: String, on: (RunNewsSettings) -> Boolean, set: (Boolean) -> Unit, tag: String, modifier: Modifier, vm: ReminderViewModel) {
    val news by vm.news.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf(false) }
    val ask = rememberAskToNotify { allowed -> denied = !allowed; if (allowed) set(true) }
    RowsCard(
        listOf({
            FitRow(
                title,
                remark = if (denied) stringResource(Res.string.reminder_denied) else null,
                trailing = {
                    FitSegments(
                        listOf(false to stringResource(Res.string.reminder_off), true to stringResource(Res.string.reminder_on)),
                        on(news), { turn -> if (turn) ask() else { denied = false; set(false) } },
                        Modifier.width(SWITCH_WIDTH).testTag(tag), container = FitColors.Raised,
                    )
                },
            )
        }),
        modifier,
    )
}

private val SWITCH_WIDTH = 132.dp
private const val SAMPLE = 2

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
