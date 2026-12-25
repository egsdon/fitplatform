package io.streethold.shared.auth

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.streethold.contracts.api.plan.TrainingGoal
import io.streethold.designsystem.FitFormPage
import io.streethold.designsystem.FitPrimaryButton
import io.streethold.designsystem.FitSecondaryButton
import io.streethold.shared.calendar.GoalTop
import io.streethold.shared.calendar.PlanAim
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.app_name
import io.streethold.shared.resources.first_text
import io.streethold.shared.resources.first_title
import io.streethold.shared.resources.sign_in
import io.streethold.shared.resources.sign_in_go_register
import io.streethold.shared.town.SkyWords
import io.streethold.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource

/** The first thing on a new phone: the hill to a goal with someone on the way up, and what the app is for. */
@Composable
fun FirstOpenScreen(onCreateAccount: () -> Unit, onSignIn: () -> Unit) = FitFormPage(
    top = { GoalTop(PlanAim(TrainingGoal.HALF_MARATHON), Modifier.fillMaxSize()) { SkyWords(stringResource(Res.string.first_title), stringResource(Res.string.first_text)) } },
    bar = { Text(stringResource(Res.string.app_name), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge) },
) {
    FitPrimaryButton(stringResource(Res.string.sign_in_go_register), onCreateAccount, Modifier.fillMaxWidth().testTag(TestTags.FIRST_CREATE))
    FitSecondaryButton(stringResource(Res.string.sign_in), onSignIn, Modifier.fillMaxWidth().testTag(TestTags.FIRST_SIGN_IN))
}
