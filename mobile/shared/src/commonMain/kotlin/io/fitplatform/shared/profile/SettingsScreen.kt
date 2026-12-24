package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextAlign
import io.fitplatform.designsystem.FitSwitchRow
import io.fitplatform.designsystem.LocalSky
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.shared.Hours
import io.fitplatform.shared.activities.ImportViewModel
import io.fitplatform.shared.activities.rememberFilePicker
import io.fitplatform.shared.calendar.PlansViewModel
import io.fitplatform.shared.health.HealthRow
import io.fitplatform.shared.plus.PlusCard
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.add_title
import io.fitplatform.shared.resources.hours_twelve
import io.fitplatform.shared.resources.hours_twenty_four
import io.fitplatform.shared.resources.import_text
import io.fitplatform.shared.resources.import_title
import io.fitplatform.shared.resources.legal_title
import io.fitplatform.shared.resources.plan_history
import io.fitplatform.shared.resources.privacy_title
import io.fitplatform.shared.resources.profile_hours
import io.fitplatform.shared.resources.profile_units
import io.fitplatform.shared.resources.settings_sky
import io.fitplatform.shared.resources.settings_title
import io.fitplatform.shared.reminders.MorningReminderPart
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.part
import io.fitplatform.domain.Features
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_row_text
import io.fitplatform.shared.resources.account_title
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.eyes_first_person
import io.fitplatform.shared.resources.profile_discard
import io.fitplatform.shared.resources.profile_not_loaded
import io.fitplatform.shared.resources.profile_save_changes
import io.fitplatform.shared.resources.profile_sign_out
import io.fitplatform.shared.resources.profile_time_zone
import io.fitplatform.shared.resources.profile_units_and_time
import io.fitplatform.shared.resources.settings_version
import io.fitplatform.shared.resources.settings_watch
import io.fitplatform.shared.resources.units_imperial
import io.fitplatform.shared.resources.units_metric
import io.fitplatform.shared.sky.SkyModel
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Which release of the app this is; empty when it doesn't say. */
data class AppVersion(val name: String)

/** Settings, opened from Me: your account, what the app is connected to, and how it behaves for you. What is picked is saved right away. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenAccount: () -> Unit, onOpenPlanHistory: () -> Unit, onOpenLegal: () -> Unit, onSetUpWatch: () -> Unit, onOpenPlus: () -> Unit, onOpenPrivacy: () -> Unit, onAddActivity: () -> Unit) {
    val vm = koinViewModel<ProfileViewModel>()
    val garmin = koinViewModel<GarminViewModel>()
    val garminState by garmin.state.collectAsStateWithLifecycle()
    val connection = garminState.connection
    val intervals = koinViewModel<IntervalsViewModel>()
    val watch by intervals.state.collectAsStateWithLifecycle()
    val imports = koinViewModel<ImportViewModel>()
    val importing by imports.state.collectAsStateWithLifecycle()
    val pickFile = rememberFilePicker(onPicked = imports::import, onError = imports::showError)
    val s by vm.state.collectAsStateWithLifecycle()
    val plans = koinViewModel<PlansViewModel>()
    val planned by plans.state.collectAsStateWithLifecycle()
    var pickZone by remember { mutableStateOf(false) }

    // Re-fetch whenever the screen comes back to the foreground, so edits made on
    // another device show up without restarting the app.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        garmin.refresh()
        intervals.refresh()
        plans.load()
        onPauseOrDispose { }
    }

    val form = s.form
    val title = stringResource(Res.string.settings_title)
    FitPage(
        sky = true,
        top = { SkyTop { SkyTitle(title) } },
        bar = { BackButton(onBack) },
        refreshing = s.refreshing && form != null,
        onRefresh = {
            vm.refresh()
            garmin.refresh()
            intervals.refresh()
        },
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
        part(key = "plus") { PlusCard(onOpenPlus, Modifier.padding(bottom = 14.dp).testTag(TestTags.OPEN_PLUS)) }
        part(key = "account") {
            RowsCard(
                listOfNotNull<@Composable () -> Unit>(
                    {
                        FitRow(
                            stringResource(Res.string.account_title), Modifier.testTag(TestTags.OPEN_ACCOUNT),
                            remark = stringResource(Res.string.account_row_text), onClick = onOpenAccount, icon = FitIcons.Profile,
                        )
                    },
                    { FitRow(stringResource(Res.string.privacy_title), Modifier.testTag(TestTags.OPEN_PRIVACY), onClick = onOpenPrivacy, icon = FitIcons.Lock) },
                    if (planned.past.isEmpty()) null else {
                        { FitRow(stringResource(Res.string.plan_history), Modifier.testTag(TestTags.PLAN_HISTORY), onClick = onOpenPlanHistory, icon = FitIcons.Calendar) }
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
        part(key = "reminder", top = 28.dp) { MorningReminderPart() }
        part(key = "sky", top = 10.dp) {
            val sky = koinInject<SkyModel>()
            RowsCard(
                listOf(
                    { FitSwitchRow(stringResource(Res.string.settings_sky), LocalSky.current.living, sky::setLiving, Modifier.testTag(TestTags.LIVING_SKY)) },
                ),
            )
        }
        part(key = "units", top = 28.dp) {
            SectionTitle(stringResource(Res.string.profile_units_and_time))
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.profile_units),
                            trailing = {
                                FitSegments(
                                    listOf(UnitSystem.METRIC to stringResource(Res.string.units_metric), UnitSystem.IMPERIAL to stringResource(Res.string.units_imperial)),
                                    form.unitSystem, { u -> vm.pick { copy(unitSystem = u) } }, Modifier.width(196.dp).testTag(TestTags.UNITS), container = FitColors.Raised,
                                )
                            },
                        )
                    },
                    {
                        FitRow(
                            stringResource(Res.string.profile_hours),
                            trailing = {
                                FitSegments(
                                    listOf(false to stringResource(Res.string.hours_twelve), true to stringResource(Res.string.hours_twenty_four)),
                                    Hours.twentyFour, Hours::pick, Modifier.width(196.dp).testTag(TestTags.HOURS), container = FitColors.Raised,
                                )
                            },
                        )
                    },
                    { FitRow(stringResource(Res.string.profile_time_zone), value = zoneCity(form.timezone), onClick = { pickZone = true }) },
                ),
            )
            errors["timezone"]?.let { FieldError(it.resolve()) }
        }
        part(key = "import", top = 28.dp) {
            RowsCard(
                listOf(
                    {
                        FitRow(
                            stringResource(Res.string.import_title), Modifier.testTag(TestTags.IMPORT),
                            remark = stringResource(Res.string.import_text), icon = FitIcons.Upload, enabled = !importing.importing, onClick = pickFile,
                        )
                    },
                    { FitRow(stringResource(Res.string.add_title), Modifier.testTag(TestTags.ADD_ACTIVITY), icon = FitIcons.Plus, onClick = onAddActivity) },
                ),
            )
            HealthRow()
            importing.message?.let {
                MessageBanner(
                    it.resolve(), Modifier.padding(top = 10.dp), isError = importing.messageIsError,
                    dismissLabel = stringResource(Res.string.action_dismiss), onDismiss = if (importing.importing) null else imports::dismissMessage,
                )
            }
        }
        // An extra for who has a watch, where the server can speak to it.
        val hasGarmin = connection?.let { it.configured || it.takesKey } == true
        val hasSending = watch.status?.available == true
        if (hasGarmin || hasSending) {
            part(key = "garmin", top = 28.dp) {
                SectionTitle(stringResource(Res.string.settings_watch))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasGarmin) GarminCard(garmin)
                    if (hasSending) WatchSetupRow(watch, onSetUpWatch)
                }
            }
        }
        part(key = "legal", top = 28.dp) {
            RowsCard(listOf({ FitRow(stringResource(Res.string.legal_title), Modifier.testTag(TestTags.LEGAL), onClick = onOpenLegal) }))
            val version = koinInject<AppVersion>().name
            val features = koinInject<Features>()
            var firstPerson by remember { mutableStateOf(features.firstPerson) }
            var taps by remember { mutableStateOf(if (firstPerson) TAPS else 0) }
            if (version.isNotEmpty()) {
                SmallNote(
                    stringResource(Res.string.settings_version, version),
                    Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { taps++ }.padding(vertical = 16.dp).testTag(TestTags.VERSION), align = TextAlign.Center,
                )
            }
            if (taps >= TAPS) {
                RowsCard(listOf({ FitSwitchRow(stringResource(Res.string.eyes_first_person), firstPerson, { features.firstPerson = it; firstPerson = it }, Modifier.testTag(TestTags.FIRST_PERSON)) }))
            }
        }
    }

    if (form != null && pickZone) TimeZoneSheet(form.timezone, { v -> vm.pick { copy(timezone = v) } }, onDismiss = { pickZone = false })
}

/** On the version, for what is still being tried ([Features]). */
private const val TAPS = 7

@Composable
private fun SignOut(vm: ProfileViewModel) =
    FitSecondaryButton(stringResource(Res.string.profile_sign_out), vm::signOut, Modifier.fillMaxWidth().testTag(TestTags.SIGN_OUT), icon = FitIcons.SignOut)

/** "Europe/Belgrade" is "Belgrade", "America/Argentina/Buenos_Aires" "Buenos Aires". */
internal fun zoneCity(id: String): String = id.substringAfterLast('/').replace('_', ' ')
