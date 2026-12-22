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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationStatus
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
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.GarminSignInResult
import io.fitplatform.shared.GarminSignInResult.Reason
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_close
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.garmin_add_key
import io.fitplatform.shared.resources.garmin_change_key
import io.fitplatform.shared.resources.garmin_checking
import io.fitplatform.shared.resources.garmin_connect
import io.fitplatform.shared.resources.garmin_connect_again
import io.fitplatform.shared.resources.garmin_connected
import io.fitplatform.shared.resources.garmin_connected_since
import io.fitplatform.shared.resources.garmin_disconnect
import io.fitplatform.shared.resources.garmin_disconnect_text
import io.fitplatform.shared.resources.garmin_disconnect_title
import io.fitplatform.shared.resources.garmin_disconnected
import io.fitplatform.shared.resources.garmin_is_connected
import io.fitplatform.shared.resources.garmin_needs_reauth
import io.fitplatform.shared.resources.garmin_no_browser
import io.fitplatform.shared.resources.garmin_not_configured
import io.fitplatform.shared.resources.garmin_not_connected
import io.fitplatform.shared.resources.garmin_open
import io.fitplatform.shared.resources.garmin_result_connected
import io.fitplatform.shared.resources.garmin_result_denied
import io.fitplatform.shared.resources.garmin_result_expired
import io.fitplatform.shared.resources.garmin_result_failed
import io.fitplatform.shared.resources.garmin_revoked
import io.fitplatform.shared.resources.garmin_step_create
import io.fitplatform.shared.resources.garmin_step_paste
import io.fitplatform.shared.resources.garmin_step_year
import io.fitplatform.shared.resources.garmin_title
import io.fitplatform.shared.resources.intervals_connecting
import io.fitplatform.shared.resources.intervals_key
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * Garmin's status, and behind it the one action that fits. Connecting opens Garmin's sign-in page in the browser; the
 * browser comes back through an app link ([io.fitplatform.shared.AppLinks]), and the status is read again. A server
 * with its owner's own Garmin key needs no sign-in page, and answers with that link right away.
 */
@Composable
fun GarminCard(vm: GarminViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(s.openUrl) {
        val url = s.openUrl ?: return@LaunchedEffect
        vm.urlHandled(runCatching { uriHandler.openUri(url) }.isSuccess)
    }
    val connection = s.connection
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = ServerClock.now().toLocalDateTime(zone).date
    val working = connection?.takeIf { it.configured && it.status == IntegrationStatus.CONNECTED }
    val connected = working != null

    FitCard(padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        FitRow(
            stringResource(if (connected) Res.string.garmin_is_connected else Res.string.garmin_title),
            Modifier.testTag(TestTags.GARMIN_CARD),
            remark = if (working != null) GarminStatus.short(working, zone, today).resolve() else statusLine(s, connection),
            onClick = vm::openSheet,
            icon = FitIcons.Watch,
        )
    }
    s.note?.let { note ->
        MessageBanner(
            note.text(), Modifier.padding(top = 8.dp), note.isError, TestTags.GARMIN_NOTE,
            dismissLabel = stringResource(Res.string.action_dismiss), onDismiss = vm::dismissNote,
        )
    }

    if (s.sheetOpen) {
        FitSheet(
            title = stringResource(Res.string.garmin_title),
            subtitle = statusLine(s, connection),
            onDismiss = vm::sheetClosed,
            buttons = { sheet ->
                when {
                    connection == null && s.loadError != null ->
                        FitPrimaryButton(stringResource(Res.string.action_try_again), { sheet.close { vm.refresh() } }, Modifier.weight(1f))
                    s.asksForKey -> FitPrimaryButton(
                        stringResource(if (s.busy) Res.string.intervals_connecting else Res.string.garmin_connect), vm::saveKey,
                        Modifier.weight(1f).testTag(TestTags.GARMIN_CONNECT), enabled = !s.busy && s.key.isNotBlank(),
                    )
                    connection == null || !connection.configured || connected -> Unit
                    else -> FitPrimaryButton(
                        stringResource(if (connection.status == IntegrationStatus.NOT_CONNECTED) Res.string.garmin_connect else Res.string.garmin_connect_again),
                        { sheet.close { vm.connect() } }, Modifier.weight(1f).testTag(TestTags.GARMIN_CONNECT), enabled = !s.busy,
                    )
                }
                if (connected && !s.asksForKey) {
                    FitSecondaryButton(
                        stringResource(Res.string.garmin_disconnect), { sheet.close { vm.askDisconnect() } },
                        Modifier.weight(1f).testTag(TestTags.GARMIN_DISCONNECT), enabled = !s.busy, container = FitColors.Field,
                    )
                }
                FitSecondaryButton(stringResource(Res.string.action_close), { sheet.close() }, container = FitColors.Field)
            },
        ) { sheet ->
            LaunchedEffect(s.keySaved) {
                if (s.keySaved) sheet.close()
            }
            when {
                s.asksForKey -> GarminKey(s, vm)
                working != null -> {
                    Text(GarminStatus.syncing(working, zone, today).resolve(), style = MaterialTheme.typography.bodyLarge)
                    if (working.takesKey) FitTextButton(stringResource(Res.string.garmin_change_key), vm::changeKey, Modifier.testTag(TestTags.GARMIN_CHANGE_KEY))
                }
            }
        }
    }

    if (s.confirmDisconnect) {
        AlertDialog(
            onDismissRequest = vm::cancelDisconnect,
            containerColor = FitColors.Raised,
            title = { Text(stringResource(Res.string.garmin_disconnect_title)) },
            text = { Text(stringResource(Res.string.garmin_disconnect_text)) },
            confirmButton = {
                TextButton(vm::disconnect, Modifier.heightIn(min = 48.dp).testTag(TestTags.GARMIN_DISCONNECT_CONFIRM), enabled = !s.busy) {
                    Text(stringResource(Res.string.garmin_disconnect), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(vm::cancelDisconnect, Modifier.heightIn(min = 48.dp), enabled = !s.busy) { Text(stringResource(Res.string.action_cancel), color = FitColors.White) }
            },
        )
    }
}

/** Where the key comes from, in three steps, then the key. */
@Composable
private fun GarminKey(s: GarminCardState, vm: GarminViewModel) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Res.string.garmin_step_create, Res.string.garmin_step_year, Res.string.garmin_step_paste).forEach {
            Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
        }
        FitTextButton(stringResource(Res.string.garmin_open), { runCatching { uriHandler.openUri(GARMIN_KEYS) } })
        FitPasswordField(
            s.key, vm::keyChanged, stringResource(Res.string.intervals_key),
            Modifier.testTag(TestTags.GARMIN_KEY),
            error = s.keyError,
            onGo = vm::saveKey,
            showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
            container = FitColors.Field,
        )
    }
}

/** Garmin Connect's page for Personal API keys. */
private const val GARMIN_KEYS = "https://connect.garmin.com/app/settings/personalApiToken"

@Composable
private fun statusLine(s: GarminCardState, connection: IntegrationDto?): String {
    if (connection == null) return s.loadError ?: stringResource(Res.string.garmin_checking)
    if (!connection.configured) return stringResource(if (connection.takesKey) Res.string.garmin_add_key else Res.string.garmin_not_configured)
    return when (connection.status) {
        IntegrationStatus.NOT_CONNECTED -> stringResource(Res.string.garmin_not_connected)
        IntegrationStatus.CONNECTED -> connection.connectedAt?.let {
            val zone = TimeZone.currentSystemDefault()
            stringResource(Res.string.garmin_connected_since, TrainingFormat.date(it.toLocalDateTime(zone).date, ServerClock.now().toLocalDateTime(zone).year).resolve())
        } ?: stringResource(Res.string.garmin_connected)
        // The server says why when it isn't about signing in: its own key ended.
        IntegrationStatus.NEEDS_REAUTH -> connection.lastError?.takeIf { connection.capabilities.activityImport }
            ?: stringResource(Res.string.garmin_needs_reauth)
        IntegrationStatus.REVOKED_BY_USER -> stringResource(Res.string.garmin_revoked)
    }
}

@Composable
private fun GarminNote.text(): String = when (this) {
    is GarminNote.Failed -> text
    GarminNote.Disconnected -> stringResource(Res.string.garmin_disconnected)
    GarminNote.NoBrowser -> stringResource(Res.string.garmin_no_browser)
    is GarminNote.SignIn -> when (val r = result) {
        GarminSignInResult.Connected -> stringResource(Res.string.garmin_result_connected)
        is GarminSignInResult.Failed -> stringResource(
            when (r.reason) {
                Reason.DENIED -> Res.string.garmin_result_denied
                Reason.EXPIRED -> Res.string.garmin_result_expired
                Reason.NOT_CONFIGURED -> Res.string.garmin_not_configured
                Reason.EXCHANGE_FAILED, Reason.PROVIDER_ERROR, Reason.UNKNOWN -> Res.string.garmin_result_failed
            },
        )
    }
}
