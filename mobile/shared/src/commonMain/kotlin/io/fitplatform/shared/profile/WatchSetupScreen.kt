package io.fitplatform.shared.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.part
import io.fitplatform.domain.inYourLanguage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.garmin_checking
import io.fitplatform.shared.resources.intervals_connect
import io.fitplatform.shared.resources.intervals_disconnect
import io.fitplatform.shared.resources.intervals_disconnect_text
import io.fitplatform.shared.resources.intervals_disconnect_title
import io.fitplatform.shared.resources.intervals_key
import io.fitplatform.shared.resources.intervals_not_configured
import io.fitplatform.shared.resources.intervals_open
import io.fitplatform.shared.resources.watch_key
import io.fitplatform.shared.resources.watch_key_text
import io.fitplatform.shared.resources.watch_account
import io.fitplatform.shared.resources.watch_account_text
import io.fitplatform.shared.resources.watch_one_left
import io.fitplatform.shared.resources.watch_open_settings
import io.fitplatform.shared.resources.watch_ready
import io.fitplatform.shared.resources.watch_row
import io.fitplatform.shared.resources.watch_row_off
import io.fitplatform.shared.resources.watch_row_on
import io.fitplatform.shared.resources.watch_setup
import io.fitplatform.shared.resources.watch_upload
import io.fitplatform.shared.resources.watch_upload_text
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.messagePart
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Where to make the account, connect Garmin, and find the API key. */
private const val INTERVALS_SITE = "https://intervals.icu"
private const val INTERVALS_SETTINGS = "https://intervals.icu/settings"

/**
 * Getting workouts on the watch without a cable, one step after the other: an intervals.icu account, its API key pasted
 * once, and "Upload planned workouts" ticked there, which the app sees by itself on coming back.
 */
@Composable
fun WatchSetupScreen(onBack: () -> Unit) {
    val vm = koinViewModel<IntervalsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.check()
        onPauseOrDispose { }
    }
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
    val status = s.status
    val title = stringResource(Res.string.watch_row)
    val line = when {
        status == null -> s.loadError ?: stringResource(Res.string.garmin_checking)
        !status.available -> stringResource(Res.string.intervals_not_configured)
        s.ready -> stringResource(Res.string.watch_ready)
        s.connected -> stringResource(Res.string.watch_one_left)
        else -> status.lastError?.takeIf { status.keyRefused }?.inYourLanguage() ?: stringResource(Res.string.watch_setup)
    }
    FitPage(sky = true, top = { SkyTop { Column { SkyTitle(title); SkyLineText(line) } } }, bar = { BackButton(onBack) }) {
        messagePart((s.error ?: status?.lastError?.takeIf { s.connected }?.inYourLanguage())?.let(UiText::Plain), true, vm::dismissError)
        if (status == null) {
            if (s.loadError != null) part(key = "again") { FitPrimaryButton(stringResource(Res.string.action_try_again), vm::check, Modifier.fillMaxWidth()) }
            return@FitPage
        }
        if (!status.available) return@FitPage
        part(key = "account") {
            Step(1, s.connected, stringResource(Res.string.watch_account), status.athleteName?.takeIf { s.connected } ?: stringResource(Res.string.watch_account_text), if (s.connected) null else {
                { FitSecondaryButton(stringResource(Res.string.intervals_open), { open(INTERVALS_SITE) }, Modifier.fillMaxWidth(), container = FitColors.Raised) }
            })
        }
        part(key = "key", top = 12.dp) {
            Step(2, s.connected, stringResource(Res.string.watch_key), stringResource(Res.string.watch_key_text).takeIf { !s.connected }, if (s.connected) null else {
                {
                    FitTextButton(stringResource(Res.string.watch_open_settings), { open(INTERVALS_SETTINGS) })
                    FitPasswordField(
                        s.key, vm::keyChanged, stringResource(Res.string.intervals_key), Modifier.testTag(TestTags.INTERVALS_KEY),
                        error = s.keyError, onGo = vm::connect,
                        showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
                        container = FitColors.Field,
                    )
                    FitPrimaryButton(
                        stringResource(Res.string.intervals_connect), vm::connect,
                        Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.INTERVALS_CONNECT), enabled = s.key.isNotBlank(), loading = s.busy,
                    )
                }
            })
        }
        part(key = "upload", top = 12.dp) {
            Step(3, s.ready, stringResource(Res.string.watch_upload), stringResource(Res.string.watch_upload_text).takeIf { !s.ready }, if (!s.connected || s.ready) null else {
                {
                    FitPrimaryButton(stringResource(Res.string.watch_open_settings), { open(INTERVALS_SETTINGS) }, Modifier.fillMaxWidth().testTag(TestTags.WATCH_OPEN_SETTINGS))
                }
            })
        }
        if (s.connected) {
            part(key = "disconnect", top = 28.dp) {
                FitSecondaryButton(stringResource(Res.string.intervals_disconnect), vm::askDisconnect, Modifier.fillMaxWidth().testTag(TestTags.INTERVALS_DISCONNECT), enabled = !s.busy)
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

/** A step: its number until it is done, then a tick. */
@Composable
private fun Step(number: Int, done: Boolean, title: String, text: String?, content: (@Composable ColumnScope.() -> Unit)?) {
    FitCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(if (done) FitColors.Accent else FitColors.Raised, CircleShape), Alignment.Center) {
                if (done) Icon(FitIcons.Check, null, Modifier.size(18.dp), tint = FitColors.OnAccent) else Text("$number", style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
        }
        if (content != null) Column(Modifier.fillMaxWidth().padding(top = 12.dp), content = content)
    }
}

/** The way to the setup page, on Settings: whether workouts reach the watch. */
@Composable
internal fun WatchSetupRow(s: IntervalsState, onOpen: () -> Unit) {
    val remark = when {
        s.status == null -> s.loadError ?: stringResource(Res.string.garmin_checking)
        s.ready -> stringResource(Res.string.watch_row_on)
        s.connected -> stringResource(Res.string.watch_one_left)
        else -> s.status.lastError?.inYourLanguage() ?: stringResource(Res.string.watch_row_off)
    }
    RowsCard(listOf({ FitRow(stringResource(Res.string.watch_row), Modifier.testTag(TestTags.INTERVALS_CARD), remark = remark, onClick = onOpen, icon = FitIcons.Watch) }))
}
