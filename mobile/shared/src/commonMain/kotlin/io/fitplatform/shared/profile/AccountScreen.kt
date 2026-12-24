package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.validation.Validation
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_email
import io.fitplatform.shared.resources.account_export_ask_text
import io.fitplatform.shared.resources.account_export_ask_title
import io.fitplatform.shared.resources.account_export_start
import io.fitplatform.shared.resources.account_password
import io.fitplatform.shared.resources.account_password_change
import io.fitplatform.shared.resources.account_password_current
import io.fitplatform.shared.resources.account_password_new
import io.fitplatform.shared.resources.account_password_text
import io.fitplatform.shared.resources.account_password_title
import io.fitplatform.shared.resources.account_phone
import io.fitplatform.shared.resources.account_phone_add
import io.fitplatform.shared.resources.account_phone_remove
import io.fitplatform.shared.resources.account_save
import io.fitplatform.shared.resources.account_saving
import io.fitplatform.shared.resources.account_since
import io.fitplatform.shared.resources.account_title
import io.fitplatform.shared.resources.account_username_text
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
import io.fitplatform.shared.resources.auth_username
import io.fitplatform.shared.resources.profile_delete_account
import io.fitplatform.shared.resources.profile_delete_dialog_text
import io.fitplatform.shared.resources.profile_delete_text
import io.fitplatform.shared.resources.profile_delete_title
import io.fitplatform.shared.resources.profile_deleting
import io.fitplatform.shared.resources.profile_export_text
import io.fitplatform.shared.resources.profile_export_title
import io.fitplatform.shared.resources.profile_preparing
import io.fitplatform.shared.resources.profile_sign_out
import io.fitplatform.shared.resources.profile_your_data
import io.fitplatform.shared.resources.profile_your_password
import io.fitplatform.shared.resources.register_password_hint
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Your account, apart from your profile: username, email, phone number, password, exporting everything, signing out and
 * deleting the account. Exporting asks first, and deleting needs the password, so neither starts from a stray tap.
 */
@Composable
fun AccountScreen(onBack: () -> Unit) {
    val vm = koinViewModel<ProfileViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val mine = koinViewModel<MyAccountViewModel>()
    val m by mine.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        mine.refresh()
        onPauseOrDispose { }
    }
    val save = rememberFileSaver(onDone = vm::exportHandled)
    // Once downloaded, ask where it goes; the view model hears back from the saver.
    LaunchedEffect(s.data.export) { s.data.export?.let(save) }
    val d = s.data
    val title = stringResource(Res.string.account_title)

    FitPage(
        sky = true,
        top = {
            val since = m.account?.let { Dates.monthYear(it.createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date).resolve() }
            SkyTop { SkyTitle(title, since?.let { stringResource(Res.string.account_since, it) }) }
        },
        bar = { BackButton(onBack) },
    ) {
        part(key = "details") {
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.auth_username), Modifier.testTag(TestTags.ACCOUNT_USERNAME),
                            remark = m.account?.username?.let { "@$it" } ?: m.problem?.resolve(), onClick = mine::openName, enabled = m.account != null,
                            value = if (m.account != null && m.account?.username == null) stringResource(Res.string.account_phone_add) else null,
                        )
                    },
                    { FitRow(stringResource(Res.string.account_email), Modifier.testTag(TestTags.ACCOUNT_EMAIL), remark = m.account?.email ?: s.profile?.email) },
                    {
                        FitRow(
                            stringResource(Res.string.account_phone), Modifier.testTag(TestTags.ACCOUNT_PHONE),
                            remark = m.account?.phone, onClick = mine::openPhone, enabled = m.account != null,
                            value = if (m.account != null && m.account?.phone == null) stringResource(Res.string.account_phone_add) else null,
                        )
                    },
                    {
                        FitRow(
                            stringResource(Res.string.account_password), Modifier.testTag(TestTags.CHANGE_PASSWORD),
                            remark = m.message?.resolve() ?: "••••••••", onClick = mine::openPassword, value = stringResource(Res.string.account_password_change),
                        )
                    },
                ),
            )
        }
        part(key = "data", top = 28.dp) {
            SectionTitle(stringResource(Res.string.profile_your_data))
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.profile_export_title), Modifier.testTag(TestTags.EXPORT_DATA),
                            remark = if (d.exporting) stringResource(Res.string.profile_preparing) else d.exportMessage?.resolve() ?: stringResource(Res.string.profile_export_text),
                            onClick = vm::askExport, enabled = !d.exporting && d.export == null,
                        )
                    },
                ),
            )
        }
        part(key = "sign-out", top = 20.dp) {
            FitSecondaryButton(stringResource(Res.string.profile_sign_out), vm::signOut, Modifier.fillMaxWidth().testTag(TestTags.SIGN_OUT), icon = FitIcons.SignOut)
        }
        // Last and on its own, away from everything tapped often.
        part(key = "delete", top = 44.dp) {
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.profile_delete_account), Modifier.testTag(TestTags.DELETE_ACCOUNT),
                            remark = stringResource(Res.string.profile_delete_text), onClick = vm::openDelete, titleColor = MaterialTheme.colorScheme.error,
                        )
                    },
                ),
            )
        }
    }

    m.name?.let { NameSheet(it, mine) }
    m.phone?.let { PhoneSheet(it, had = m.account?.phone != null, mine) }
    m.password?.let { ChangePassword(it, mine) }
    if (d.exportAsked) ExportAsk(vm)
    if (d.deleteOpen) DeleteAccount(d, vm)
}

/** The name to sign in with and to be found by. It can be changed, but not taken away. */
@Composable
private fun NameSheet(form: NameForm, vm: MyAccountViewModel) {
    FitSheet(
        title = stringResource(Res.string.auth_username),
        onDismiss = vm::closeName,
        buttons = {
            FitPrimaryButton(
                stringResource(if (form.saving) Res.string.account_saving else Res.string.account_save), vm::saveName,
                Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = !form.saving && form.typed.isNotBlank(),
            )
        },
    ) {
        FitTextField(
            form.typed, vm::onName, stringResource(Res.string.auth_username), Modifier.testTag(TestTags.USERNAME_FIELD),
            error = form.error?.resolve(), prefix = "@", keyboardType = KeyboardType.Email, enabled = !form.saving, onGo = vm::saveName,
        )
        SmallNote(stringResource(Res.string.account_username_text), Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun PhoneSheet(form: PhoneForm, had: Boolean, vm: MyAccountViewModel) {
    FitSheet(
        title = stringResource(Res.string.account_phone),
        onDismiss = vm::closePhone,
        buttons = {
            FitPrimaryButton(
                stringResource(if (form.saving) Res.string.account_saving else Res.string.account_save), { vm.savePhone() },
                Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = !form.saving && form.typed.isNotBlank(),
            )
            if (had) FitSecondaryButton(stringResource(Res.string.account_phone_remove), { vm.savePhone("") }, enabled = !form.saving, container = FitColors.Field)
        },
    ) {
        FitTextField(
            form.typed, vm::onPhone, stringResource(Res.string.account_phone), Modifier.testTag(TestTags.PHONE_FIELD),
            error = form.error?.resolve(), keyboardType = KeyboardType.Phone, enabled = !form.saving,
        )
    }
}

@Composable
private fun ChangePassword(form: PasswordForm, vm: MyAccountViewModel) {
    val showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide)
    AlertDialog(
        onDismissRequest = vm::closePassword,
        containerColor = FitColors.Raised,
        title = { Text(stringResource(Res.string.account_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.account_password_text))
                FitPasswordField(
                    form.current, vm::onCurrentPassword, stringResource(Res.string.account_password_current),
                    Modifier.testTag(TestTags.CURRENT_PASSWORD), error = form.currentError?.resolve(), container = FitColors.Field, showHide = showHide,
                )
                FitPasswordField(
                    form.new, vm::onNewPassword, stringResource(Res.string.account_password_new),
                    Modifier.testTag(TestTags.NEW_PASSWORD), error = form.newError?.resolve(), container = FitColors.Field, showHide = showHide,
                    placeholder = stringResource(Res.string.register_password_hint, Validation.PASSWORD_MIN), onGo = vm::changePassword,
                )
            }
        },
        confirmButton = {
            TextButton(vm::changePassword, Modifier.heightIn(min = 48.dp).testTag(TestTags.CONFIRM_PASSWORD), enabled = !form.saving) {
                Text(stringResource(if (form.saving) Res.string.account_saving else Res.string.account_password_change), color = FitColors.Accent)
            }
        },
        dismissButton = {
            TextButton(vm::closePassword, Modifier.heightIn(min = 48.dp), enabled = !form.saving) { Text(stringResource(Res.string.action_cancel), color = FitColors.White) }
        },
    )
}

@Composable
private fun ExportAsk(vm: ProfileViewModel) {
    AlertDialog(
        onDismissRequest = vm::closeExport,
        containerColor = FitColors.Raised,
        title = { Text(stringResource(Res.string.account_export_ask_title)) },
        text = { Text(stringResource(Res.string.account_export_ask_text)) },
        confirmButton = {
            TextButton(vm::exportData, Modifier.heightIn(min = 48.dp).testTag(TestTags.CONFIRM_EXPORT)) {
                Text(stringResource(Res.string.account_export_start), color = FitColors.Accent)
            }
        },
        dismissButton = {
            TextButton(vm::closeExport, Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.action_cancel), color = FitColors.White) }
        },
    )
}

@Composable
private fun DeleteAccount(d: YourDataState, vm: ProfileViewModel) {
    AlertDialog(
        onDismissRequest = vm::closeDelete,
        containerColor = FitColors.Raised,
        title = { Text(stringResource(Res.string.profile_delete_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.profile_delete_dialog_text))
                FitPasswordField(
                    d.password, vm::onDeletePassword, stringResource(Res.string.profile_your_password),
                    Modifier.fillMaxWidth().testTag(TestTags.DELETE_PASSWORD),
                    error = d.deleteError?.resolve(), container = FitColors.Field,
                    showHide = stringResource(Res.string.auth_show) to stringResource(Res.string.auth_hide),
                )
            }
        },
        confirmButton = {
            TextButton(vm::deleteAccount, Modifier.heightIn(min = 48.dp).testTag(TestTags.CONFIRM_DELETE), enabled = !d.deleting) {
                Text(stringResource(if (d.deleting) Res.string.profile_deleting else Res.string.profile_delete_account), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(vm::closeDelete, Modifier.heightIn(min = 48.dp), enabled = !d.deleting) { Text(stringResource(Res.string.action_cancel), color = FitColors.White) }
        },
    )
}
