package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.shared.GarminSignInResult
import io.fitplatform.shared.GarminSignInResult.Reason
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.garmin_checking
import io.fitplatform.shared.resources.garmin_connect
import io.fitplatform.shared.resources.garmin_connect_again
import io.fitplatform.shared.resources.garmin_connected
import io.fitplatform.shared.resources.garmin_connected_since
import io.fitplatform.shared.resources.garmin_disconnect
import io.fitplatform.shared.resources.garmin_disconnect_text
import io.fitplatform.shared.resources.garmin_disconnect_title
import io.fitplatform.shared.resources.garmin_disconnected
import io.fitplatform.shared.resources.garmin_needs_reauth
import io.fitplatform.shared.resources.garmin_no_browser
import io.fitplatform.shared.resources.garmin_not_configured
import io.fitplatform.shared.resources.garmin_not_connected
import io.fitplatform.shared.resources.garmin_result_connected
import io.fitplatform.shared.resources.garmin_result_denied
import io.fitplatform.shared.resources.garmin_result_expired
import io.fitplatform.shared.resources.garmin_result_failed
import io.fitplatform.shared.resources.garmin_revoked
import io.fitplatform.shared.resources.garmin_title
import io.fitplatform.shared.ui.TestTags
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * Garmin's status and the one action that fits it. Connecting opens Garmin's sign-in page in the browser; the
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

    FitCard(Modifier.testTag(TestTags.GARMIN_CARD)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(FitIcons.Watch, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.garmin_title), style = MaterialTheme.typography.titleMedium)
                val line = when {
                    connection == null && s.loadError != null -> s.loadError!!
                    connection == null -> stringResource(Res.string.garmin_checking)
                    !connection.configured -> stringResource(Res.string.garmin_not_configured)
                    else -> when (connection.status) {
                        IntegrationStatus.NOT_CONNECTED -> stringResource(Res.string.garmin_not_connected)
                        IntegrationStatus.CONNECTED -> connection.connectedAt?.let {
                            val day = it.toLocalDateTime(TimeZone.currentSystemDefault()).date
                            val thisYear = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).year
                            stringResource(Res.string.garmin_connected_since, TrainingFormat.date(day, thisYear).resolve())
                        } ?: stringResource(Res.string.garmin_connected)
                        // The server says why when it isn't about signing in: its own key ended.
                        IntegrationStatus.NEEDS_REAUTH -> connection.lastError?.takeIf { connection.capabilities.activityImport }
                            ?: stringResource(Res.string.garmin_needs_reauth)
                        IntegrationStatus.REVOKED_BY_USER -> stringResource(Res.string.garmin_revoked)
                    }
                }
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                connection == null && s.loadError != null ->
                    FitSecondaryButton(stringResource(Res.string.action_try_again), onClick = vm::refresh)
                connection == null || !connection.configured -> Unit
                connection.status == IntegrationStatus.CONNECTED ->
                    FitSecondaryButton(
                        stringResource(Res.string.garmin_disconnect),
                        onClick = vm::askDisconnect,
                        enabled = !s.busy,
                        modifier = Modifier.testTag(TestTags.GARMIN_DISCONNECT),
                    )
                else ->
                    FitSecondaryButton(
                        stringResource(if (connection.status == IntegrationStatus.NOT_CONNECTED) Res.string.garmin_connect else Res.string.garmin_connect_again),
                        onClick = vm::connect,
                        enabled = !s.busy,
                        modifier = Modifier.testTag(TestTags.GARMIN_CONNECT),
                    )
            }
        }
        if (connection?.configured == true && connection.status == IntegrationStatus.CONNECTED) {
            val zone = TimeZone.currentSystemDefault()
            Text(
                GarminStatus.syncing(connection, zone, Clock.System.now().toLocalDateTime(zone).date).resolve(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        s.note?.let { note ->
            MessageBanner(note.text(), Modifier.testTag(TestTags.GARMIN_NOTE), isError = note.isError)
            TextButton(onClick = vm::dismissNote) { Text(stringResource(Res.string.action_dismiss)) }
        }
    }

    if (s.confirmDisconnect) {
        AlertDialog(
            onDismissRequest = vm::cancelDisconnect,
            title = { Text(stringResource(Res.string.garmin_disconnect_title)) },
            text = { Text(stringResource(Res.string.garmin_disconnect_text)) },
            confirmButton = {
                TextButton(onClick = vm::disconnect, enabled = !s.busy, modifier = Modifier.testTag(TestTags.GARMIN_DISCONNECT_CONFIRM)) {
                    Text(stringResource(Res.string.garmin_disconnect))
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelDisconnect, enabled = !s.busy) { Text(stringResource(Res.string.action_cancel)) } },
        )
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
