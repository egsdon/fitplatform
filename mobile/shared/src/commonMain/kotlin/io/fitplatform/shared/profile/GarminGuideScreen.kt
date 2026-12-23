package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.garmin_connect
import io.fitplatform.shared.resources.garmin_guide
import io.fitplatform.shared.resources.garmin_guide_done
import io.fitplatform.shared.resources.garmin_guide_note
import io.fitplatform.shared.resources.garmin_linked
import io.fitplatform.shared.resources.garmin_open
import io.fitplatform.shared.resources.garmin_step_copy
import io.fitplatform.shared.resources.garmin_step_copy_text
import io.fitplatform.shared.resources.garmin_step_create
import io.fitplatform.shared.resources.garmin_step_create_text
import io.fitplatform.shared.resources.garmin_step_open
import io.fitplatform.shared.resources.garmin_step_open_text
import io.fitplatform.shared.resources.garmin_step_paste
import io.fitplatform.shared.resources.garmin_title
import io.fitplatform.shared.resources.intervals_key
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyLineText
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Garmin Connect's page for Personal API keys. */
private const val GARMIN_KEYS = "https://connect.garmin.com/app/settings/personalApiToken"

/** Linking your own Garmin account, step by step: a key made at Garmin (developer.garmin.com, Personal API), pasted here. */
@Composable
fun GarminGuideScreen(onBack: () -> Unit) {
    val vm = koinViewModel<GarminViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val done = s.keySaved
    val line = stringResource(if (done) Res.string.garmin_linked else Res.string.garmin_guide)
    FitPage(sky = true, top = { SkyTop { Column { SkyTitle(stringResource(Res.string.garmin_title)); SkyLineText(line) } } }, bar = { BackButton(onBack) }) {
        part(key = "open") {
            SetupStep(1, done, stringResource(Res.string.garmin_step_open), stringResource(Res.string.garmin_step_open_text).takeIf { !done }, if (done) null else {
                { FitSecondaryButton(stringResource(Res.string.garmin_open), { runCatching { uriHandler.openUri(GARMIN_KEYS) } }, Modifier.fillMaxWidth(), container = FitColors.Raised) }
            })
        }
        part(key = "create", top = 12.dp) {
            SetupStep(2, done, stringResource(Res.string.garmin_step_create), stringResource(Res.string.garmin_step_create_text).takeIf { !done }, null)
        }
        part(key = "copy", top = 12.dp) {
            SetupStep(3, done, stringResource(Res.string.garmin_step_copy), stringResource(Res.string.garmin_step_copy_text).takeIf { !done }, null)
        }
        part(key = "paste", top = 12.dp) {
            SetupStep(4, done, stringResource(Res.string.garmin_step_paste), null, if (done) null else {
                {
                    FitPasswordField(
                        s.key, vm::keyChanged, stringResource(Res.string.intervals_key), Modifier.testTag(TestTags.GARMIN_KEY),
                        error = s.keyError, onGo = vm::saveKey,
                        showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
                        container = FitColors.Field,
                    )
                    FitPrimaryButton(
                        stringResource(Res.string.garmin_connect), vm::saveKey,
                        Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.GARMIN_CONNECT), enabled = s.key.isNotBlank(), loading = s.busy,
                    )
                }
            })
        }
        part(key = "note", top = 14.dp) {
            if (done) FitPrimaryButton(stringResource(Res.string.garmin_guide_done), onBack, Modifier.fillMaxWidth().testTag(TestTags.GARMIN_GUIDE_DONE))
            else SmallNote(stringResource(Res.string.garmin_guide_note), Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
    }
}
