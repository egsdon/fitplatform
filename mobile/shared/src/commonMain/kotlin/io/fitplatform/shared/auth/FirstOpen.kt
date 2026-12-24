package io.fitplatform.shared.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.app_name
import io.fitplatform.shared.resources.first_text
import io.fitplatform.shared.resources.first_title
import io.fitplatform.shared.resources.sign_in
import io.fitplatform.shared.resources.sign_in_go_register
import io.fitplatform.shared.town.DarkTownTop
import io.fitplatform.shared.town.SkyWords
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** The first thing on a new phone: a town with a single lamp, and what lights the others. */
@Composable
fun FirstOpenScreen(onCreateAccount: () -> Unit, onSignIn: () -> Unit) = FitPage(
    picture = true, handle = false,
    top = { DarkTownTop(looking = false) { SkyWords(stringResource(Res.string.first_title), stringResource(Res.string.first_text)) } },
    bar = { Text(stringResource(Res.string.app_name), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge) },
) {
    part(key = "ways") {
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 440.dp).fillMaxWidth()) {
            FitPrimaryButton(stringResource(Res.string.sign_in_go_register), onCreateAccount, Modifier.fillMaxWidth().testTag(TestTags.FIRST_CREATE))
            FitSecondaryButton(stringResource(Res.string.sign_in), onSignIn, Modifier.fillMaxWidth().padding(top = 10.dp).testTag(TestTags.FIRST_SIGN_IN))
        }
    }
}
