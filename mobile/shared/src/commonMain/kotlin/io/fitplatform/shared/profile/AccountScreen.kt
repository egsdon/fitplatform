package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.Streets
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_export_ask_text
import io.fitplatform.shared.resources.account_export_ask_title
import io.fitplatform.shared.resources.account_export_start
import io.fitplatform.shared.resources.account_signed_in_as
import io.fitplatform.shared.resources.account_title
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.auth_hide
import io.fitplatform.shared.resources.auth_show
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
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Your account, apart from your profile: who is signed in, exporting everything, signing out and deleting the
 * account. Exporting asks first, and deleting needs the password, so neither starts from a stray tap.
 */
@Composable
fun AccountScreen(onBack: () -> Unit) {
    val vm = koinViewModel<ProfileViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val save = rememberFileSaver(onDone = vm::exportHandled)
    // Once downloaded, ask where it goes; the view model hears back from the saver.
    LaunchedEffect(s.data.export) { s.data.export?.let(save) }
    val d = s.data
    val title = stringResource(Res.string.account_title)

    FitPage(
        top = { Streets(Modifier.fillMaxWidth().height(pageTopPadding() + 40.dp + PanelOverlap)) },
        bar = { BackButton(onBack) },
        scrolledTitle = title,
    ) {
        part(key = "who") {
            Text(title, Modifier.testTag(TestTags.SCREEN_TITLE).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            s.profile?.email?.let {
                Text(stringResource(Res.string.account_signed_in_as, it), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            }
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

    if (d.exportAsked) ExportAsk(vm)
    if (d.deleteOpen) DeleteAccount(d, vm)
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
