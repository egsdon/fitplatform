package io.fitplatform.shared.auth

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitFormPage
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.TrailColor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.shared.AppLinks
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.app_name
import io.fitplatform.shared.resources.auth_email
import io.fitplatform.shared.resources.auth_email_hint
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_password
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.auth_username
import io.fitplatform.shared.resources.auth_who
import io.fitplatform.shared.resources.code_again
import io.fitplatform.shared.resources.code_again_in
import io.fitplatform.shared.resources.code_label
import io.fitplatform.shared.resources.confirm_change
import io.fitplatform.shared.resources.confirm_go
import io.fitplatform.shared.resources.confirm_line
import io.fitplatform.shared.resources.confirm_title
import io.fitplatform.shared.resources.confirm_wrong_email
import io.fitplatform.shared.resources.register_create
import io.fitplatform.shared.resources.register_differ
import io.fitplatform.shared.resources.register_go_sign_in
import io.fitplatform.shared.resources.register_have_one
import io.fitplatform.shared.resources.register_invited
import io.fitplatform.shared.resources.register_key
import io.fitplatform.shared.resources.register_key_line
import io.fitplatform.shared.resources.register_name
import io.fitplatform.shared.resources.register_next
import io.fitplatform.shared.resources.register_password_hint
import io.fitplatform.shared.resources.register_repeat
import io.fitplatform.shared.resources.register_subtitle
import io.fitplatform.shared.resources.register_who
import io.fitplatform.shared.resources.sign_in
import io.fitplatform.shared.resources.sign_in_forgot
import io.fitplatform.shared.resources.sign_in_go_register
import io.fitplatform.shared.resources.sign_in_new_here
import io.fitplatform.shared.resources.sign_in_subtitle
import io.fitplatform.shared.resources.sign_in_title
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoginScreen(onCreateAccount: () -> Unit, onForgot: (String) -> Unit) {
    val vm = koinViewModel<LoginViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    AuthPage(
        stringResource(Res.string.sign_in_title), stringResource(Res.string.sign_in_subtitle),
        foot = {
            // A new password goes by email: a username typed here is of no use there.
            FitTextButton(stringResource(Res.string.sign_in_forgot), { onForgot(s.email.trim().takeIf { '@' in it }.orEmpty()) }, Modifier.align(Alignment.CenterHorizontally).testTag(TestTags.FORGOT))
            Other(stringResource(Res.string.sign_in_new_here), stringResource(Res.string.sign_in_go_register), onCreateAccount, Modifier.testTag(TestTags.GO_REGISTER))
        },
    ) {
        FitTextField(
            s.email, vm::onEmail, stringResource(Res.string.auth_who), Modifier.testTag(TestTags.EMAIL),
            error = s.fieldErrors["email"], keyboardType = KeyboardType.Email, next = true,
        )
        FitPasswordField(
            s.password, vm::onPassword, stringResource(Res.string.auth_password), Modifier.testTag(TestTags.PASSWORD),
            error = s.fieldErrors["password"], onGo = vm::submit, showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
        )
        s.message?.let { MessageBanner(it, isError = true, tag = TestTags.MESSAGE) }
        FitPrimaryButton(stringResource(Res.string.sign_in), vm::submit, Modifier.fillMaxWidth().testTag(TestTags.SIGN_IN), loading = s.loading)
    }
}

/** Who it is, then what they sign in with, then the code from their email: three short pages, each whole on the screen. */
@Composable
fun RegisterScreen(onBackToLogin: () -> Unit) {
    val vm = koinViewModel<RegisterViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val invite by AppLinks.invite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) { invite?.let(vm::onInvite) }
    val back = if (s.codeNeeded) vm::editEmail else vm::back
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = s.codeNeeded || s.second, onBackCompleted = back)
    // The way on the hills is as far as the sign-up is.
    val way = animateFloatAsState(if (s.codeNeeded) 0.86f else if (s.second) 0.55f else 0.22f, tween(600))
    AuthPage(
        title = stringResource(if (s.codeNeeded) Res.string.confirm_title else if (s.second) Res.string.register_key else Res.string.register_who),
        subtitle = when {
            s.codeNeeded -> stringResource(Res.string.confirm_line, s.email.trim())
            s.second -> stringResource(Res.string.register_key_line, s.username.trim())
            s.invite.isNotEmpty() -> stringResource(Res.string.register_invited)
            else -> stringResource(Res.string.register_subtitle)
        },
        way = { way.value },
        onBack = back.takeIf { s.codeNeeded || s.second },
        foot = {
            when {
                s.codeNeeded -> {
                    CodeAgain(s.again, vm::codeAgain)
                    Other(stringResource(Res.string.confirm_wrong_email), stringResource(Res.string.confirm_change), vm::editEmail)
                }
                !s.second -> Other(stringResource(Res.string.register_have_one), stringResource(Res.string.register_go_sign_in), onBackToLogin)
            }
        },
    ) {
        when {
            s.codeNeeded -> ConfirmEmail(s, vm)
            s.second -> SignInWith(s, vm)
            else -> Who(s, vm)
        }
    }
}

@Composable
private fun Who(s: RegisterUiState, vm: RegisterViewModel) {
    FitTextField(s.displayName, vm::onDisplayName, stringResource(Res.string.register_name), Modifier.testTag(TestTags.REGISTER_NAME), error = s.fieldErrors["displayName"], next = true)
    FitTextField(
        s.username, vm::onUsername, stringResource(Res.string.auth_username), Modifier.testTag(TestTags.REGISTER_USERNAME),
        // The email's keyboard: it neither corrects nor starts with a capital.
        error = s.fieldErrors["username"], prefix = "@", keyboardType = KeyboardType.Email, onGo = vm::next,
    )
    s.message?.let { MessageBanner(it, isError = true) }
    FitPrimaryButton(stringResource(Res.string.register_next), vm::next, Modifier.fillMaxWidth().testTag(TestTags.REGISTER_NEXT))
}

@Composable
private fun SignInWith(s: RegisterUiState, vm: RegisterViewModel) {
    val first = remember { FocusRequester() }
    // Whoever comes from the page before goes on typing.
    LaunchedEffect(Unit) { if (s.email.isEmpty()) first.requestFocus() }
    val showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide)
    FitTextField(
        s.email, vm::onEmail, stringResource(Res.string.auth_email), Modifier.focusRequester(first).testTag(TestTags.REGISTER_EMAIL),
        error = s.fieldErrors["email"], placeholder = stringResource(Res.string.auth_email_hint), keyboardType = KeyboardType.Email, next = true,
    )
    FitPasswordField(
        s.password, vm::onPassword, stringResource(Res.string.auth_password), Modifier.testTag(TestTags.REGISTER_PASSWORD),
        error = s.fieldErrors["password"], placeholder = stringResource(Res.string.register_password_hint, Validation.PASSWORD_MIN), showHide = showHide, next = true,
    )
    FitPasswordField(
        s.repeat, vm::onRepeat, stringResource(Res.string.register_repeat), Modifier.testTag(TestTags.REGISTER_REPEAT),
        error = if (s.differ) stringResource(Res.string.register_differ) else null, onGo = vm::submit, showHide = showHide,
    )
    // The phone's own time zone goes along; it only needs a word when the server doesn't know it.
    s.fieldErrors["timezone"]?.let { FieldError(it) }
    s.message?.let { MessageBanner(it, isError = true) }
    FitPrimaryButton(stringResource(Res.string.register_create), vm::submit, Modifier.fillMaxWidth().testTag(TestTags.CREATE_ACCOUNT), loading = s.loading)
}

/** The last step of a new account: the code from its email. */
@Composable
private fun ConfirmEmail(s: RegisterUiState, vm: RegisterViewModel) {
    FitTextField(
        s.code, vm::onCode, stringResource(Res.string.code_label), Modifier.testTag(TestTags.EMAIL_CODE),
        error = s.fieldErrors["emailCode"], keyboardType = KeyboardType.Number,
    )
    s.message?.let { MessageBanner(it, isError = true) }
    FitPrimaryButton(stringResource(Res.string.confirm_go), vm::submit, Modifier.fillMaxWidth().testTag(TestTags.CONFIRM_EMAIL), loading = s.loading)
}

/** A new code, once the server would send one. */
@Composable
internal fun ColumnScope.CodeAgain(seconds: Int, onSend: () -> Unit) = FitTextButton(
    if (seconds > 0) stringResource(Res.string.code_again_in, seconds) else stringResource(Res.string.code_again),
    onSend, Modifier.align(Alignment.CenterHorizontally), enabled = seconds == 0,
)

private val AuthHills = SkyHills.plain()
private val AuthTrail = listOf(SkyLine(TrailColor, dotted = true, below = 9.dp))
private val AuthWay = AuthTrail + SkyLine(FitColors.Accent, below = 9.dp)
private val AuthHere = listOf(SkyDot(0f, 6.dp, FitColors.Accent, below = 9.dp, ends = true))

/**
 * A run under the sky of right now, and under it a short form, whole on the screen. [way] is how much of the run is
 * done, where the form is one of several. [foot] is what else there is to do, away while something is typed.
 */
@Composable
internal fun AuthPage(
    title: String, subtitle: String, way: (() -> Float)? = null, onBack: (() -> Unit)? = null,
    foot: @Composable ColumnScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    FitFormPage(
        top = {
            BoxWithConstraints {
                // The app's name stands where the back button would: neither the sun nor the moon goes behind it.
                val name = if (onBack == null) (maxHeight - pageTopPadding()).coerceAtLeast(0.dp) else null
                SkyTop(
                    Modifier.fillMaxSize(), hills = AuthHills, room = 0.dp, lines = if (way == null) AuthTrail else AuthWay,
                    dots = if (way == null) emptyList() else AuthHere, gone = way, wordsDownTo = name,
                )
            }
        },
        bar = { if (onBack != null) BackButton(onBack) else Text(stringResource(Res.string.app_name), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge) },
    ) {
        Column {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            if (!typing) Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
        }
        content()
        if (!typing) foot()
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
