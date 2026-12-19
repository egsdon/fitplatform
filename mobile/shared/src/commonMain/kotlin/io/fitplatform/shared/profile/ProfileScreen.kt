package io.fitplatform.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.fitplatform.designsystem.FitPullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPasswordField
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.domain.ThemeMode
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.profile_about_you
import io.fitplatform.shared.resources.profile_appearance
import io.fitplatform.shared.resources.profile_birth_date
import io.fitplatform.shared.resources.profile_birth_date_placeholder
import io.fitplatform.shared.resources.profile_connections
import io.fitplatform.shared.resources.profile_delete_account
import io.fitplatform.shared.resources.profile_delete_account_ellipsis
import io.fitplatform.shared.resources.profile_delete_dialog_text
import io.fitplatform.shared.resources.profile_delete_text
import io.fitplatform.shared.resources.profile_delete_title
import io.fitplatform.shared.resources.profile_deleting
import io.fitplatform.shared.resources.profile_discard
import io.fitplatform.shared.resources.profile_export
import io.fitplatform.shared.resources.profile_export_text
import io.fitplatform.shared.resources.profile_export_title
import io.fitplatform.shared.resources.profile_heart_rate
import io.fitplatform.shared.resources.profile_height
import io.fitplatform.shared.resources.profile_hr_sources
import io.fitplatform.shared.resources.profile_kilometres
import io.fitplatform.shared.resources.profile_max_hr
import io.fitplatform.shared.resources.profile_miles
import io.fitplatform.shared.resources.profile_name
import io.fitplatform.shared.resources.profile_not_loaded
import io.fitplatform.shared.resources.profile_not_set
import io.fitplatform.shared.resources.profile_preparing
import io.fitplatform.shared.resources.profile_rest_days
import io.fitplatform.shared.resources.profile_resting_hr
import io.fitplatform.shared.resources.profile_save_changes
import io.fitplatform.shared.resources.profile_sex_female
import io.fitplatform.shared.resources.profile_sex_male
import io.fitplatform.shared.resources.profile_sex_other
import io.fitplatform.shared.resources.profile_sign_out
import io.fitplatform.shared.resources.profile_source_entered
import io.fitplatform.shared.resources.profile_source_estimated
import io.fitplatform.shared.resources.profile_source_measured
import io.fitplatform.shared.resources.profile_source_not_set
import io.fitplatform.shared.resources.profile_theme_dark
import io.fitplatform.shared.resources.profile_theme_light
import io.fitplatform.shared.resources.profile_theme_system
import io.fitplatform.shared.resources.profile_time_zone
import io.fitplatform.shared.resources.profile_time_zone_placeholder
import io.fitplatform.shared.resources.profile_training
import io.fitplatform.shared.resources.profile_units_and_time
import io.fitplatform.shared.resources.profile_use_device_time_zone
import io.fitplatform.shared.resources.profile_weight
import io.fitplatform.shared.resources.profile_your_data
import io.fitplatform.shared.resources.profile_your_password
import io.fitplatform.shared.resources.tab_profile
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.resources.unit_cm
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen() {
    val vm = koinViewModel<ProfileViewModel>()
    val garmin = koinViewModel<GarminViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val theme by vm.themeMode.collectAsStateWithLifecycle()

    // Re-fetch whenever the screen comes back to the foreground, so edits made on
    // another device show up without restarting the app.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        garmin.refresh()
        onPauseOrDispose { }
    }

    val form = s.form
    if (form == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (s.loading || s.refreshing) {
                CircularProgressIndicator()
            } else {
                Column0(s.message?.resolve() ?: stringResource(Res.string.profile_not_loaded), onRetry = vm::refresh)
            }
        }
        return
    }
    val err = s.fieldErrors.mapValues { (_, v) -> v.resolve() }

    FitPullToRefreshBox(
        isRefreshing = s.refreshing,
        onRefresh = { vm.refresh(); garmin.refresh() },
        modifier = Modifier.fillMaxSize(),
    ) {
        TabPage(
            title = stringResource(Res.string.tab_profile),
            subtitle = s.profile?.email,
            actions = {
                IconButton(onClick = vm::signOut, modifier = Modifier.testTag(TestTags.SIGN_OUT)) { Icon(FitIcons.SignOut, contentDescription = stringResource(Res.string.profile_sign_out)) }
            },
        ) {
            s.message?.let { MessageBanner(it.resolve(), Modifier.testTag(TestTags.MESSAGE), isError = s.messageIsError) }

            SectionHeader(stringResource(Res.string.profile_about_you))
            FitCard {
                FitTextField(form.displayName, { v -> vm.edit { copy(displayName = v) } }, stringResource(Res.string.profile_name), error = err["displayName"])
                Spacer(Modifier.height(8.dp))
                Choice(
                    options = listOf(
                        Sex.FEMALE to stringResource(Res.string.profile_sex_female),
                        Sex.MALE to stringResource(Res.string.profile_sex_male),
                        Sex.OTHER to stringResource(Res.string.profile_sex_other),
                        Sex.UNSPECIFIED to stringResource(Res.string.profile_not_set),
                    ),
                    selected = form.sex,
                    onSelect = { v -> vm.edit { copy(sex = v) } },
                )
                Spacer(Modifier.height(8.dp))
                FitTextField(form.birthDate, { v -> vm.edit { copy(birthDate = v) } }, stringResource(Res.string.profile_birth_date), error = err["birthDate"], placeholder = stringResource(Res.string.profile_birth_date_placeholder))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FitTextField(form.heightCm, { v -> vm.edit { copy(heightCm = v) } }, stringResource(Res.string.profile_height), Modifier.weight(1f), error = err["heightCm"], suffix = stringResource(Res.string.unit_cm), keyboardType = KeyboardType.Decimal)
                    FitTextField(form.weightKg, { v -> vm.edit { copy(weightKg = v) } }, stringResource(Res.string.profile_weight), Modifier.weight(1f).testTag(TestTags.WEIGHT), error = err["weightKg"], suffix = stringResource(Res.string.unit_kg), keyboardType = KeyboardType.Decimal)
                }
            }

            SectionHeader(stringResource(Res.string.profile_heart_rate))
            FitCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FitTextField(form.maxHr, { v -> vm.edit { copy(maxHr = v) } }, stringResource(Res.string.profile_max_hr), Modifier.weight(1f), error = err["maxHr"], suffix = stringResource(Res.string.unit_bpm), keyboardType = KeyboardType.Number)
                    FitTextField(form.restingHr, { v -> vm.edit { copy(restingHr = v) } }, stringResource(Res.string.profile_resting_hr), Modifier.weight(1f), error = err["restingHr"], suffix = stringResource(Res.string.unit_bpm), keyboardType = KeyboardType.Number)
                }
                Text(
                    stringResource(Res.string.profile_hr_sources, sourceLabel(s.profile?.maxHrSource), sourceLabel(s.profile?.restingHrSource)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionHeader(stringResource(Res.string.profile_training))
            FitCard {
                Text(stringResource(Res.string.profile_rest_days), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..7).forEach { iso ->
                        FilterChip(
                            selected = iso in form.restDays,
                            onClick = { vm.edit { copy(restDays = if (iso in restDays) restDays - iso else restDays + iso) } },
                            label = { Text(TrainingFormat.shortDayName(iso).resolve()) },
                        )
                    }
                }
                err["preferredRestDays"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }

            SectionHeader(stringResource(Res.string.profile_units_and_time))
            FitCard {
                Choice(
                    options = listOf(UnitSystem.METRIC to stringResource(Res.string.profile_kilometres), UnitSystem.IMPERIAL to stringResource(Res.string.profile_miles)),
                    selected = form.unitSystem,
                    onSelect = { v -> vm.edit { copy(unitSystem = v) } },
                )
                Spacer(Modifier.height(8.dp))
                FitTextField(form.timezone, { v -> vm.edit { copy(timezone = v) } }, stringResource(Res.string.profile_time_zone), error = err["timezone"], placeholder = stringResource(Res.string.profile_time_zone_placeholder))
                val device = TimeZone.currentSystemDefault().id
                if (form.timezone != device) {
                    TextButton(onClick = { vm.edit { copy(timezone = device) } }) { Text(stringResource(Res.string.profile_use_device_time_zone, device)) }
                }
            }

            if (s.dirty) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FitPrimaryButton(stringResource(Res.string.profile_save_changes), vm::save, Modifier.weight(1f).testTag(TestTags.SAVE_PROFILE), loading = s.saving)
                    TextButton(onClick = vm::discardChanges) { Text(stringResource(Res.string.profile_discard)) }
                }
            }

            SectionHeader(stringResource(Res.string.profile_appearance))
            FitCard {
                Choice(
                    options = listOf(
                        ThemeMode.SYSTEM to stringResource(Res.string.profile_theme_system),
                        ThemeMode.LIGHT to stringResource(Res.string.profile_theme_light),
                        ThemeMode.DARK to stringResource(Res.string.profile_theme_dark),
                    ),
                    selected = theme,
                    onSelect = vm::setThemeMode,
                )
            }

            SectionHeader(stringResource(Res.string.profile_connections))
            GarminCard(garmin)

            YourData(s.data, vm)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                label = { Text(label, maxLines = 1) },
            )
        }
    }
}

@Composable
private fun Column0(message: String, onRetry: () -> Unit) {
    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onRetry) { Text(stringResource(Res.string.action_try_again)) }
    }
}

@Composable
private fun sourceLabel(source: ValueSource?) = stringResource(
    when (source) {
        ValueSource.MEASURED -> Res.string.profile_source_measured
        ValueSource.CALCULATED -> Res.string.profile_source_estimated
        ValueSource.USER_ENTERED -> Res.string.profile_source_entered
        null -> Res.string.profile_source_not_set
    },
)

@Composable
private fun YourData(d: YourDataState, vm: ProfileViewModel) {
    val save = rememberFileSaver(onDone = vm::exportHandled)
    // Once downloaded, ask where it goes; the view model hears back from the saver.
    LaunchedEffect(d.export) { d.export?.let(save) }

    SectionHeader(stringResource(Res.string.profile_your_data))
    FitCard {
        Text(stringResource(Res.string.profile_export_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(Res.string.profile_export_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        FitSecondaryButton(
            stringResource(if (d.exporting) Res.string.profile_preparing else Res.string.profile_export),
            onClick = vm::exportData,
            modifier = Modifier.testTag(TestTags.EXPORT_DATA),
            enabled = !d.exporting && d.export == null,
        )
        d.exportMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it.resolve(),
                style = MaterialTheme.typography.bodySmall,
                color = if (d.exportFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    FitCard {
        Text(stringResource(Res.string.profile_delete_account), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(Res.string.profile_delete_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = vm::openDelete,
            modifier = Modifier.testTag(TestTags.DELETE_ACCOUNT),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(Res.string.profile_delete_account_ellipsis)) }
    }

    if (d.deleteOpen) {
        AlertDialog(
            onDismissRequest = vm::closeDelete,
            title = { Text(stringResource(Res.string.profile_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(Res.string.profile_delete_dialog_text))
                    FitPasswordField(
                        d.password, vm::onDeletePassword, stringResource(Res.string.profile_your_password),
                        Modifier.fillMaxWidth().testTag(TestTags.DELETE_PASSWORD),
                        error = d.deleteError?.resolve(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = vm::deleteAccount,
                    enabled = !d.deleting,
                    modifier = Modifier.testTag(TestTags.CONFIRM_DELETE),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(if (d.deleting) Res.string.profile_deleting else Res.string.profile_delete_account)) }
            },
            dismissButton = { TextButton(onClick = vm::closeDelete, enabled = !d.deleting) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}
