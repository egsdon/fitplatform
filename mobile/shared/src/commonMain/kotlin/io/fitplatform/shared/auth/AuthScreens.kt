package io.fitplatform.shared.auth

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.AppLinks
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.app_name
import io.fitplatform.shared.resources.auth_email
import io.fitplatform.shared.resources.auth_email_hint
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_password
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.code_again
import io.fitplatform.shared.resources.code_again_in
import io.fitplatform.shared.resources.code_label
import io.fitplatform.shared.resources.confirm_change
import io.fitplatform.shared.resources.confirm_go
import io.fitplatform.shared.resources.confirm_line
import io.fitplatform.shared.resources.confirm_title
import io.fitplatform.shared.resources.confirm_wrong_email
import io.fitplatform.shared.resources.register_create
import io.fitplatform.shared.resources.register_go_sign_in
import io.fitplatform.shared.resources.register_have_one
import io.fitplatform.shared.resources.register_invite
import io.fitplatform.shared.resources.register_invite_hint
import io.fitplatform.shared.resources.register_name
import io.fitplatform.shared.resources.register_password_hint
import io.fitplatform.shared.resources.register_subtitle
import io.fitplatform.shared.resources.register_title
import io.fitplatform.shared.resources.sign_in
import io.fitplatform.shared.resources.sign_in_forgot
import io.fitplatform.shared.resources.sign_in_go_register
import io.fitplatform.shared.resources.sign_in_new_here
import io.fitplatform.shared.resources.sign_in_subtitle
import io.fitplatform.shared.resources.sign_in_title
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.heroHeight
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoginScreen(onCreateAccount: () -> Unit, onForgot: (String) -> Unit) {
    val vm = koinViewModel<LoginViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    AuthPage(title = stringResource(Res.string.sign_in_title), subtitle = stringResource(Res.string.sign_in_subtitle), map = 0.44f) {
        FitTextField(
            s.email, vm::onEmail, stringResource(Res.string.auth_email), Modifier.testTag(TestTags.EMAIL),
            error = s.fieldErrors["email"], placeholder = stringResource(Res.string.auth_email_hint), keyboardType = KeyboardType.Email, next = true,
        )
        FitPasswordField(
            s.password, vm::onPassword, stringResource(Res.string.auth_password), Modifier.testTag(TestTags.PASSWORD),
            error = s.fieldErrors["password"], onGo = vm::submit, showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
        )
        s.message?.let { MessageBanner(it, isError = true, tag = TestTags.MESSAGE) }
        FitPrimaryButton(stringResource(Res.string.sign_in), vm::submit, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.SIGN_IN), loading = s.loading)
        FitTextButton(stringResource(Res.string.sign_in_forgot), { onForgot(s.email.trim()) }, Modifier.align(Alignment.CenterHorizontally).testTag(TestTags.FORGOT))
        Other(stringResource(Res.string.sign_in_new_here), stringResource(Res.string.sign_in_go_register), onCreateAccount, Modifier.testTag(TestTags.GO_REGISTER))
    }
}

@Composable
fun RegisterScreen(onBackToLogin: () -> Unit) {
    val vm = koinViewModel<RegisterViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val invite by AppLinks.invite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) { invite?.let(vm::onInvite) }
    if (s.codeNeeded) return ConfirmEmail(s, vm)
    AuthPage(title = stringResource(Res.string.register_title), subtitle = stringResource(Res.string.register_subtitle), map = 0.3f) {
        FitTextField(s.displayName, vm::onDisplayName, stringResource(Res.string.register_name), Modifier.testTag(TestTags.REGISTER_NAME), error = s.fieldErrors["displayName"], next = true)
        FitTextField(
            s.email, vm::onEmail, stringResource(Res.string.auth_email), Modifier.testTag(TestTags.REGISTER_EMAIL),
            error = s.fieldErrors["email"], placeholder = stringResource(Res.string.auth_email_hint), keyboardType = KeyboardType.Email, next = true,
        )
        FitTextField(
            s.invite, vm::onInvite, stringResource(Res.string.register_invite), Modifier.testTag(TestTags.REGISTER_INVITE),
            error = s.fieldErrors["inviteCode"], placeholder = stringResource(Res.string.register_invite_hint), next = true,
        )
        FitPasswordField(
            s.password, vm::onPassword, stringResource(Res.string.auth_password), Modifier.testTag(TestTags.REGISTER_PASSWORD),
            error = s.fieldErrors["password"],
            placeholder = stringResource(Res.string.register_password_hint, Validation.PASSWORD_MIN),
            onGo = vm::submit,
            showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
        )
        // The phone's own time zone goes along; it only needs a word when the server doesn't know it.
        s.fieldErrors["timezone"]?.let { FieldError(it) }
        s.message?.let { MessageBanner(it, isError = true) }
        FitPrimaryButton(stringResource(Res.string.register_create), vm::submit, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.CREATE_ACCOUNT), loading = s.loading)
        Other(stringResource(Res.string.register_have_one), stringResource(Res.string.register_go_sign_in), onBackToLogin)
    }
}

/** The last step of a new account: the code from its email. */
@Composable
private fun ConfirmEmail(s: RegisterUiState, vm: RegisterViewModel) {
    AuthPage(title = stringResource(Res.string.confirm_title), subtitle = stringResource(Res.string.confirm_line, s.email.trim()), map = 0.3f) {
        FitTextField(
            s.code, vm::onCode, stringResource(Res.string.code_label), Modifier.testTag(TestTags.EMAIL_CODE),
            error = s.fieldErrors["emailCode"], keyboardType = KeyboardType.Number,
        )
        s.message?.let { MessageBanner(it, isError = true) }
        FitPrimaryButton(stringResource(Res.string.confirm_go), vm::submit, Modifier.fillMaxWidth().padding(top = 8.dp).testTag(TestTags.CONFIRM_EMAIL), loading = s.loading)
        CodeAgain(s.again, vm::codeAgain)
        Other(stringResource(Res.string.confirm_wrong_email), stringResource(Res.string.confirm_change), vm::editEmail)
    }
}

/** A new code, once the server would send one. */
@Composable
internal fun ColumnScope.CodeAgain(seconds: Int, onSend: () -> Unit) = FitTextButton(
    if (seconds > 0) stringResource(Res.string.code_again_in, seconds) else stringResource(Res.string.code_again),
    onSend, Modifier.align(Alignment.CenterHorizontally), enabled = seconds == 0,
)

private val AuthHills = SkyHills.plain()
private val AuthTrail = listOf(SkyLine(TrailColor, dotted = true, below = 9.dp))

/** A run under the sky of right now, and under it the form, which gets the picture's room while the keyboard is open. */
@Composable
internal fun AuthPage(title: String, subtitle: String, map: Float, content: @Composable ColumnScope.() -> Unit) {
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val full = heroHeight(map)
    val shown by animateDpAsState(if (typing) pageTopPadding() + 24.dp else full, tween(200))
    FitPage(
        modifier = Modifier.imePadding(),
        sky = true,
        top = { SkyTop(hills = AuthHills, room = 0.dp, height = shown, lines = AuthTrail) },
        bar = { Text(stringResource(Res.string.app_name), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge) },
    ) {
        part(key = "form") {
            Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 440.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                    Text(subtitle, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                }
                content()
            }
        }
    }
}

/** "New here? **Create an account**" */
@Composable
internal fun ColumnScope.Other(question: String, action: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
        Text(
            buildAnnotatedString {
                append("$question ")
                withStyle(SpanStyle(color = FitColors.White, fontWeight = FontWeight.SemiBold)) { append(action) }
            },
            style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
        )
    }
}
