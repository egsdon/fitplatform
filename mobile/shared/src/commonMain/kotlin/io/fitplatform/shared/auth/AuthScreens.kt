package io.fitplatform.shared.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.auth_email
import io.fitplatform.shared.resources.auth_password
import io.fitplatform.shared.resources.register_create
import io.fitplatform.shared.resources.register_go_sign_in
import io.fitplatform.shared.resources.register_name
import io.fitplatform.shared.resources.register_password_hint
import io.fitplatform.shared.resources.register_subtitle
import io.fitplatform.shared.resources.register_time_zone
import io.fitplatform.shared.resources.register_title
import io.fitplatform.shared.resources.sign_in
import io.fitplatform.shared.resources.sign_in_go_register
import io.fitplatform.shared.resources.sign_in_subtitle
import io.fitplatform.shared.resources.sign_in_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoginScreen(onCreateAccount: () -> Unit) {
    val vm = koinViewModel<LoginViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    AuthScaffold(title = stringResource(Res.string.sign_in_title), subtitle = stringResource(Res.string.sign_in_subtitle)) {
        FitTextField(s.email, vm::onEmail, stringResource(Res.string.auth_email), Modifier.testTag(TestTags.EMAIL), error = s.fieldErrors["email"], keyboardType = KeyboardType.Email, next = true)
        FitPasswordField(s.password, vm::onPassword, stringResource(Res.string.auth_password), Modifier.testTag(TestTags.PASSWORD), error = s.fieldErrors["password"], onGo = vm::submit)
        s.message?.let { MessageBanner(it, Modifier.testTag(TestTags.MESSAGE), isError = true) }
        FitPrimaryButton(stringResource(Res.string.sign_in), vm::submit, Modifier.fillMaxWidth().testTag(TestTags.SIGN_IN), loading = s.loading)
        TextButton(onClick = onCreateAccount, modifier = Modifier.align(Alignment.CenterHorizontally).testTag(TestTags.GO_REGISTER)) {
            Text(stringResource(Res.string.sign_in_go_register))
        }
    }
}

@Composable
fun RegisterScreen(onBackToLogin: () -> Unit) {
    val vm = koinViewModel<RegisterViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    AuthScaffold(title = stringResource(Res.string.register_title), subtitle = stringResource(Res.string.register_subtitle)) {
        FitTextField(s.displayName, vm::onDisplayName, stringResource(Res.string.register_name), Modifier.testTag(TestTags.REGISTER_NAME), error = s.fieldErrors["displayName"], next = true)
        FitTextField(s.email, vm::onEmail, stringResource(Res.string.auth_email), Modifier.testTag(TestTags.REGISTER_EMAIL), error = s.fieldErrors["email"], keyboardType = KeyboardType.Email, next = true)
        FitPasswordField(
            s.password, vm::onPassword, stringResource(Res.string.auth_password), Modifier.testTag(TestTags.REGISTER_PASSWORD),
            error = s.fieldErrors["password"],
            placeholder = stringResource(Res.string.register_password_hint, Validation.PASSWORD_MIN),
            onGo = vm::submit,
        )
        Text(
            stringResource(Res.string.register_time_zone, s.timezone) + (s.fieldErrors["timezone"]?.let { " ($it)" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        s.message?.let { MessageBanner(it, isError = true) }
        FitPrimaryButton(stringResource(Res.string.register_create), vm::submit, Modifier.fillMaxWidth().testTag(TestTags.CREATE_ACCOUNT), loading = s.loading)
        TextButton(onClick = onBackToLogin, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(Res.string.register_go_sign_in))
        }
    }
}

@Composable
private fun AuthScaffold(title: String, subtitle: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.height(24.dp))
            Wordmark()
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.headlineLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun Wordmark() {
    Text(
        buildAnnotatedString {
            append("FIT")
            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("PLATFORM") }
        },
        style = MaterialTheme.typography.titleLarge,
    )
}
