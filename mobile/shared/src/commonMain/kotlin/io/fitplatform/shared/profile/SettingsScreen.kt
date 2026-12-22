package io.fitplatform.shared.profile

import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import io.fitplatform.shared.activities.ImportViewModel
import io.fitplatform.shared.activities.rememberFilePicker
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.import_text
import io.fitplatform.shared.resources.import_title
import io.fitplatform.shared.resources.tab_settings
import io.fitplatform.shared.reminders.MorningReminderPart
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.PanelOverlap
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.Streets
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_row_text
import io.fitplatform.shared.resources.account_title
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.profile_discard
import io.fitplatform.shared.resources.profile_distance
import io.fitplatform.shared.resources.profile_kilometres
import io.fitplatform.shared.resources.profile_miles
import io.fitplatform.shared.resources.profile_not_loaded
import io.fitplatform.shared.resources.profile_save_changes
import io.fitplatform.shared.resources.profile_saving
import io.fitplatform.shared.resources.profile_sign_out
import io.fitplatform.shared.resources.profile_time_zone
import io.fitplatform.shared.resources.profile_units_and_time
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The Settings tab: you, what the app is connected to, and how it behaves for you. What is picked is saved right away. */
@Composable
fun SettingsScreen(onOpenProfile: () -> Unit, onOpenAccount: () -> Unit) {
    val vm = koinViewModel<ProfileViewModel>()
    val garmin = koinViewModel<GarminViewModel>()
    val intervals = koinViewModel<IntervalsViewModel>()
    val imports = koinViewModel<ImportViewModel>()
    val importing by imports.state.collectAsStateWithLifecycle()
    val pickFile = rememberFilePicker(onPicked = imports::import, onError = imports::showError)
    val s by vm.state.collectAsStateWithLifecycle()
    val photos = koinViewModel<PhotoViewModel>()
    val photo by photos.state.collectAsStateWithLifecycle()
    var pickZone by remember { mutableStateOf(false) }

    // Re-fetch whenever the screen comes back to the foreground, so edits made on
    // another device show up without restarting the app.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        photos.refresh()
        garmin.refresh()
        intervals.refresh()
        onPauseOrDispose { }
    }

    val form = s.form
    FitPage(
        top = { Streets(Modifier.fillMaxWidth().height(pageTopPadding() + 40.dp + PanelOverlap)) },
        bar = { PageTitle(stringResource(Res.string.tab_settings)) },
        refreshing = s.refreshing && form != null,
        onRefresh = {
            vm.refresh()
            garmin.refresh()
            intervals.refresh()
        },
        picture = true,
    ) {
        if (form == null) {
            if (s.loading || s.refreshing) {
                loadingPart()
            } else {
                part(key = "failed") {
                    EmptyState(
                        icon = FitIcons.Profile,
                        title = stringResource(Res.string.profile_not_loaded),
                        message = s.message?.resolve().orEmpty(),
                        action = { FitPrimaryButton(stringResource(Res.string.action_try_again), vm::refresh) },
                    )
                }
                // Reachable even when nothing loads: signing in again is one way out of that.
                part(key = "sign-out") { SignOut(vm) }
            }
            return@FitPage
        }
        val errors = s.fieldErrors
        part(key = "who") { Who(form.displayName, s, photo.photo, onOpenProfile) }
        part(key = "account", top = 10.dp) {
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.account_title), Modifier.testTag(TestTags.OPEN_ACCOUNT),
                            remark = stringResource(Res.string.account_row_text), onClick = onOpenAccount, icon = FitIcons.Profile,
                        )
                    },
                ),
            )
        }
        part(key = "message") {
            s.message?.takeIf { s.messageIsError }?.let { MessageBanner(it.resolve(), Modifier.padding(top = 14.dp), isError = true, tag = TestTags.MESSAGE) }
            if (s.dirty && !s.saving) {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitPrimaryButton(stringResource(Res.string.profile_save_changes), vm::save, Modifier.weight(1f).testTag(TestTags.SAVE_PROFILE))
                    FitSecondaryButton(stringResource(Res.string.profile_discard), vm::discardChanges)
                }
            }
        }
        part(key = "garmin", top = 28.dp) { GarminCard(garmin) }
        part(key = "intervals", top = 10.dp) { IntervalsCard(intervals) }
        part(key = "import", top = 10.dp) {
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.import_title), Modifier.testTag(TestTags.IMPORT),
                            remark = stringResource(Res.string.import_text), icon = FitIcons.Upload, enabled = !importing.importing, onClick = pickFile,
                        )
                    },
                ),
            )
            importing.message?.let {
                MessageBanner(
                    it.resolve(), Modifier.padding(top = 10.dp), isError = importing.messageIsError,
                    dismissLabel = stringResource(Res.string.action_dismiss), onDismiss = if (importing.importing) null else imports::dismissMessage,
                )
            }
        }
        part(key = "reminder", top = 28.dp) { MorningReminderPart() }
        part(key = "units", top = 28.dp) {
            SectionTitle(stringResource(Res.string.profile_units_and_time))
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.profile_distance),
                            trailing = {
                                FitSegments(
                                    listOf(UnitSystem.METRIC to stringResource(Res.string.profile_kilometres), UnitSystem.IMPERIAL to stringResource(Res.string.profile_miles)),
                                    form.unitSystem, { u -> vm.pick { copy(unitSystem = u) } }, Modifier.width(176.dp), container = FitColors.Raised,
                                )
                            },
                        )
                    },
                    { FitRow(stringResource(Res.string.profile_time_zone), value = zoneCity(form.timezone), onClick = { pickZone = true }) },
                ),
            )
            errors["timezone"]?.let { FieldError(it.resolve()) }
        }
    }

    if (form != null && pickZone) TimeZoneSheet(form.timezone, { v -> vm.pick { copy(timezone = v) } }, onDismiss = { pickZone = false })
}

@Composable
private fun SignOut(vm: ProfileViewModel) =
    FitSecondaryButton(stringResource(Res.string.profile_sign_out), vm::signOut, Modifier.fillMaxWidth().testTag(TestTags.SIGN_OUT), icon = FitIcons.SignOut)

/** Your picture and name, and under it your address or how saving went; leads to your profile. */
@Composable
private fun Who(name: String, s: ProfileUiState, photo: ImageBitmap?, onOpen: () -> Unit) {
    val done = s.message?.takeIf { !s.messageIsError }
    val line = when {
        s.saving -> stringResource(Res.string.profile_saving)
        done != null -> done.resolve()
        else -> s.profile?.email.orEmpty()
    }
    FitCard(Modifier.testTag(TestTags.OPEN_PROFILE), onClick = onOpen, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(name, photo, 64.dp)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                SaveLine(line, done != null, s.saving)
            }
            Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
        }
    }
}

/** Under your name: saying aloud how saving went. */
@Composable
internal fun SaveLine(line: String, done: Boolean, saving: Boolean) = Text(
    line,
    (if (done) Modifier.testTag(TestTags.MESSAGE) else Modifier).semantics { if (saving || done) liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

/** "Europe/Belgrade" is "Belgrade", "America/Argentina/Buenos_Aires" "Buenos Aires". */
internal fun zoneCity(id: String): String = id.substringAfterLast('/').replace('_', ' ')
