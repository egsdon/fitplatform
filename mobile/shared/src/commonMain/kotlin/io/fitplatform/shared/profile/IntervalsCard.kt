package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_close
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.garmin_checking
import io.fitplatform.shared.resources.intervals_connect
import io.fitplatform.shared.resources.intervals_connected
import io.fitplatform.shared.resources.intervals_connected_as
import io.fitplatform.shared.resources.intervals_connecting
import io.fitplatform.shared.resources.intervals_disconnect
import io.fitplatform.shared.resources.intervals_disconnect_text
import io.fitplatform.shared.resources.intervals_disconnect_title
import io.fitplatform.shared.resources.intervals_disconnected
import io.fitplatform.shared.resources.intervals_key
import io.fitplatform.shared.resources.intervals_next_days
import io.fitplatform.shared.resources.intervals_not_configured
import io.fitplatform.shared.resources.intervals_not_sendable
import io.fitplatform.shared.resources.intervals_off
import io.fitplatform.shared.resources.intervals_open
import io.fitplatform.shared.resources.intervals_result_connected
import io.fitplatform.shared.resources.intervals_sent
import io.fitplatform.shared.resources.intervals_sheet_free
import io.fitplatform.shared.resources.intervals_sheet_title
import io.fitplatform.shared.resources.intervals_step_account
import io.fitplatform.shared.resources.intervals_step_garmin
import io.fitplatform.shared.resources.intervals_step_key
import io.fitplatform.shared.resources.intervals_title
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Where to make the account and find the API key. */
private const val INTERVALS_SETTINGS = "https://intervals.icu/settings"

/**
 * intervals.icu, the free way to put planned workouts on a Garmin watch without a cable. Connecting takes the API key
 * from its settings, pasted once; the server keeps it and sends the plan there, and intervals.icu sends the next 7
 * days on to Garmin Connect.
 */
@Composable
fun IntervalsCard(vm: IntervalsViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val status = s.status
    val connected = status?.connected == true

    FitCard(padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        FitRow(
            stringResource(Res.string.intervals_title),
            Modifier.testTag(TestTags.INTERVALS_CARD),
            remark = remark(s, status),
            onClick = vm::openSheet,
            icon = FitIcons.Calendar,
        )
    }
    s.note?.let { note ->
        MessageBanner(
            note.text(), Modifier.padding(top = 8.dp), note.isError, TestTags.INTERVALS_NOTE,
            dismissLabel = stringResource(Res.string.action_dismiss), onDismiss = vm::dismissNote,
        )
    }

    if (s.sheetOpen) {
        val canConnect = status != null && status.available && !connected
        FitSheet(
            title = stringResource(if (connected) Res.string.intervals_title else Res.string.intervals_sheet_title),
            subtitle = when {
                status == null -> s.loadError ?: stringResource(Res.string.garmin_checking)
                connected -> status.athleteName?.let { stringResource(Res.string.intervals_connected_as, it) } ?: stringResource(Res.string.intervals_connected)
                !status.available -> stringResource(Res.string.intervals_not_configured)
                else -> stringResource(Res.string.intervals_sheet_free)
            },
            onDismiss = vm::sheetClosed,
            buttons = { sheet ->
                when {
                    status == null && s.loadError != null ->
                        FitPrimaryButton(stringResource(Res.string.action_try_again), vm::refresh, Modifier.weight(1f))
                    connected -> FitSecondaryButton(
                        stringResource(Res.string.intervals_disconnect), { sheet.close { vm.askDisconnect() } },
                        Modifier.weight(1f).testTag(TestTags.INTERVALS_DISCONNECT), enabled = !s.busy, container = FitColors.Field,
                    )
                    canConnect -> FitPrimaryButton(
                        stringResource(if (s.busy) Res.string.intervals_connecting else Res.string.intervals_connect), vm::connect,
                        Modifier.weight(1f).testTag(TestTags.INTERVALS_CONNECT), enabled = !s.busy && s.key.isNotBlank(),
                    )
                }
                FitSecondaryButton(stringResource(Res.string.action_close), { sheet.close() }, container = FitColors.Field)
            },
        ) { sheet ->
            LaunchedEffect(s.justConnected) {
                if (s.justConnected) sheet.close()
            }
            when {
                connected -> Connected(status)
                canConnect -> HowToConnect(s, vm)
            }
        }
    }

    if (s.confirmDisconnect) {
        AlertDialog(
            onDismissRequest = vm::cancelDisconnect,
            containerColor = FitColors.Raised,
            title = { Text(stringResource(Res.string.intervals_disconnect_title)) },
            text = { Text(stringResource(Res.string.intervals_disconnect_text)) },
            confirmButton = {
                TextButton(vm::disconnect, Modifier.heightIn(min = 48.dp).testTag(TestTags.INTERVALS_DISCONNECT_CONFIRM), enabled = !s.busy) {
                    Text(stringResource(Res.string.intervals_disconnect), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(vm::cancelDisconnect, Modifier.heightIn(min = 48.dp), enabled = !s.busy) { Text(stringResource(Res.string.action_cancel), color = FitColors.White) }
            },
        )
    }
}

@Composable
private fun Connected(status: IntervalsDto) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.intervals_next_days), style = MaterialTheme.typography.bodyLarge)
        if (status.notSendable > 0) {
            Text(pluralStringResource(Res.plurals.intervals_not_sendable, status.notSendable, status.notSendable), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
        }
        status.lastError?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted) }
    }
}

/** The three steps at intervals.icu, then the key. A key it stopped accepting says so first. */
@Composable
private fun HowToConnect(s: IntervalsCardState, vm: IntervalsViewModel) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        s.status?.lastError?.takeIf { s.status.keyRefused }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        listOf(Res.string.intervals_step_account, Res.string.intervals_step_garmin, Res.string.intervals_step_key).forEach {
            Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
        }
        FitTextButton(stringResource(Res.string.intervals_open), { runCatching { uriHandler.openUri(INTERVALS_SETTINGS) } })
        FitPasswordField(
            s.key, vm::keyChanged, stringResource(Res.string.intervals_key),
            Modifier.testTag(TestTags.INTERVALS_KEY),
            error = s.keyError,
            onGo = vm::connect,
            showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
            container = FitColors.Field,
        )
    }
}

@Composable
private fun remark(s: IntervalsCardState, status: IntervalsDto?): String = when {
    status == null -> s.loadError ?: stringResource(Res.string.garmin_checking)
    !status.available -> stringResource(Res.string.intervals_not_configured)
    status.keyRefused -> status.lastError ?: stringResource(Res.string.intervals_off)
    status.connected -> status.lastError
        ?: if (status.upcoming > 0) pluralStringResource(Res.plurals.intervals_sent, status.upcoming, status.upcoming) else stringResource(Res.string.intervals_connected)
    else -> stringResource(Res.string.intervals_off)
}

@Composable
private fun IntervalsNote.text(): String = when (this) {
    IntervalsNote.Connected -> stringResource(Res.string.intervals_result_connected)
    IntervalsNote.Disconnected -> stringResource(Res.string.intervals_disconnected)
    is IntervalsNote.Failed -> text
}
