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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.TimeZone
import org.koin.compose.viewmodel.koinViewModel

private val dayLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen() {
    val vm = koinViewModel<ProfileViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val theme by vm.themeMode.collectAsStateWithLifecycle()

    // Re-fetch whenever the screen comes back to the foreground, so edits made on
    // another device show up without restarting the app.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    val form = s.form
    if (form == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (s.loading || s.refreshing) {
                CircularProgressIndicator()
            } else {
                Column0(s.message ?: "Couldn't load your profile.", onRetry = vm::refresh)
            }
        }
        return
    }
    val err = s.fieldErrors

    PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        TabPage(
            title = "Profile",
            subtitle = s.profile?.email,
            actions = {
                IconButton(onClick = vm::signOut, modifier = Modifier.testTag(TestTags.SIGN_OUT)) { Icon(FitIcons.SignOut, contentDescription = "Sign out") }
            },
        ) {
            s.message?.let { MessageBanner(it, Modifier.testTag(TestTags.MESSAGE), isError = s.messageIsError) }

            SectionHeader("About you")
            FitCard {
                FitTextField(form.displayName, { v -> vm.edit { copy(displayName = v) } }, "Name", error = err["displayName"])
                Spacer(Modifier.height(8.dp))
                Choice(
                    options = listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.OTHER to "Other", Sex.UNSPECIFIED to "Not set"),
                    selected = form.sex,
                    onSelect = { v -> vm.edit { copy(sex = v) } },
                )
                Spacer(Modifier.height(8.dp))
                FitTextField(form.birthDate, { v -> vm.edit { copy(birthDate = v) } }, "Birth date", error = err["birthDate"], placeholder = "YYYY-MM-DD")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FitTextField(form.heightCm, { v -> vm.edit { copy(heightCm = v) } }, "Height", Modifier.weight(1f), error = err["heightCm"], suffix = "cm", keyboardType = KeyboardType.Decimal)
                    FitTextField(form.weightKg, { v -> vm.edit { copy(weightKg = v) } }, "Weight", Modifier.weight(1f).testTag(TestTags.WEIGHT), error = err["weightKg"], suffix = "kg", keyboardType = KeyboardType.Decimal)
                }
            }

            SectionHeader("Heart rate")
            FitCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FitTextField(form.maxHr, { v -> vm.edit { copy(maxHr = v) } }, "Max HR", Modifier.weight(1f), error = err["maxHr"], suffix = "bpm", keyboardType = KeyboardType.Number)
                    FitTextField(form.restingHr, { v -> vm.edit { copy(restingHr = v) } }, "Resting HR", Modifier.weight(1f), error = err["restingHr"], suffix = "bpm", keyboardType = KeyboardType.Number)
                }
                Text(
                    "Max HR: ${sourceLabel(s.profile?.maxHrSource)} · Resting HR: ${sourceLabel(s.profile?.restingHrSource)}. " +
                        "Values measured by your watch will replace typed ones once Garmin sync is available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionHeader("Training")
            FitCard {
                Text("Preferred rest days", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    dayLabels.forEachIndexed { i, label ->
                        val iso = i + 1
                        FilterChip(
                            selected = iso in form.restDays,
                            onClick = { vm.edit { copy(restDays = if (iso in restDays) restDays - iso else restDays + iso) } },
                            label = { Text(label) },
                        )
                    }
                }
                err["preferredRestDays"]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }

            SectionHeader("Units and time")
            FitCard {
                Choice(
                    options = listOf(UnitSystem.METRIC to "Kilometres", UnitSystem.IMPERIAL to "Miles"),
                    selected = form.unitSystem,
                    onSelect = { v -> vm.edit { copy(unitSystem = v) } },
                )
                Spacer(Modifier.height(8.dp))
                FitTextField(form.timezone, { v -> vm.edit { copy(timezone = v) } }, "Time zone", error = err["timezone"], placeholder = "e.g. Europe/Belgrade")
                val device = TimeZone.currentSystemDefault().id
                if (form.timezone != device) {
                    TextButton(onClick = { vm.edit { copy(timezone = device) } }) { Text("Use this device's time zone ($device)") }
                }
            }

            if (s.dirty) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FitPrimaryButton("Save changes", vm::save, Modifier.weight(1f).testTag(TestTags.SAVE_PROFILE), loading = s.saving)
                    TextButton(onClick = vm::discardChanges) { Text("Discard") }
                }
            }

            SectionHeader("Appearance (this device)")
            FitCard {
                Choice(
                    options = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"),
                    selected = theme,
                    onSelect = vm::setThemeMode,
                )
            }

            SectionHeader("Connections")
            FitCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(FitIcons.Watch, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text("Garmin Connect", style = MaterialTheme.typography.titleMedium)
                        Text("Not available yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FitSecondaryButton("Connect", onClick = {}, enabled = false)
                }
            }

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
        TextButton(onClick = onRetry) { Text("Try again") }
    }
}

private fun sourceLabel(source: ValueSource?) = when (source) {
    ValueSource.MEASURED -> "measured by device"
    ValueSource.CALCULATED -> "estimated"
    ValueSource.USER_ENTERED -> "entered by you"
    null -> "not set"
}

@Composable
private fun YourData(d: YourDataState, vm: ProfileViewModel) {
    val save = rememberFileSaver(onDone = vm::exportHandled)
    // Once downloaded, ask where it goes; the view model hears back from the saver.
    LaunchedEffect(d.export) { d.export?.let(save) }

    SectionHeader("Your data")
    FitCard {
        Text("Export your data", style = MaterialTheme.typography.titleMedium)
        Text(
            "A ZIP of everything stored about you: your profile, each activity with every recorded sample and the " +
                "file you imported, your plans, and what the coach was told.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        FitSecondaryButton(
            if (d.exporting) "Preparing…" else "Export",
            onClick = vm::exportData,
            modifier = Modifier.testTag(TestTags.EXPORT_DATA),
            enabled = !d.exporting && d.export == null,
        )
        d.exportMessage?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (d.exportFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    FitCard {
        Text("Delete account", style = MaterialTheme.typography.titleMedium)
        Text(
            "Deletes your account and everything in it. It can't be undone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = vm::openDelete,
            modifier = Modifier.testTag(TestTags.DELETE_ACCOUNT),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Delete account…") }
    }

    if (d.deleteOpen) {
        AlertDialog(
            onDismissRequest = vm::closeDelete,
            title = { Text("Delete your account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "This deletes your account and everything in it: your profile, activities and the files you " +
                            "imported, plans, and the coach's history. It can't be undone. To keep a copy, export your data first.",
                    )
                    FitPasswordField(
                        d.password, vm::onDeletePassword, "Your password",
                        Modifier.fillMaxWidth().testTag(TestTags.DELETE_PASSWORD),
                        error = d.deleteError,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = vm::deleteAccount,
                    enabled = !d.deleting,
                    modifier = Modifier.testTag(TestTags.CONFIRM_DELETE),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(if (d.deleting) "Deleting…" else "Delete account") }
            },
            dismissButton = { TextButton(onClick = vm::closeDelete, enabled = !d.deleting) { Text("Cancel") } },
        )
    }
}
