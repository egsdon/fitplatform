package io.fitplatform.shared.profile

import io.fitplatform.shared.shoes.ShoesPart
import io.fitplatform.shared.reminders.MorningReminderPart
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.designsystem.DayPicker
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
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.pageTopPadding
import io.fitplatform.designsystem.part
import io.fitplatform.shared.Dates
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.home.initials
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.account_row_text
import io.fitplatform.shared.resources.account_title
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.profile_about_you
import io.fitplatform.shared.resources.profile_birth_date
import io.fitplatform.shared.resources.profile_discard
import io.fitplatform.shared.resources.profile_distance
import io.fitplatform.shared.resources.profile_heart_rate
import io.fitplatform.shared.resources.profile_height
import io.fitplatform.shared.resources.profile_hr_highest
import io.fitplatform.shared.resources.profile_hr_resting
import io.fitplatform.shared.resources.profile_kilometres
import io.fitplatform.shared.resources.profile_max_hr
import io.fitplatform.shared.resources.profile_miles
import io.fitplatform.shared.resources.profile_name
import io.fitplatform.shared.resources.profile_not_loaded
import io.fitplatform.shared.resources.profile_not_set
import io.fitplatform.shared.resources.profile_rest_days
import io.fitplatform.shared.resources.profile_resting_hr
import io.fitplatform.shared.resources.profile_save_changes
import io.fitplatform.shared.resources.profile_saving
import io.fitplatform.shared.resources.profile_sex
import io.fitplatform.shared.resources.profile_sex_female
import io.fitplatform.shared.resources.profile_sex_male
import io.fitplatform.shared.resources.profile_sex_other
import io.fitplatform.shared.resources.profile_sign_out
import io.fitplatform.shared.resources.profile_source_entered
import io.fitplatform.shared.resources.profile_source_estimated
import io.fitplatform.shared.resources.profile_source_measured
import io.fitplatform.shared.resources.profile_source_not_set
import io.fitplatform.shared.resources.profile_time_zone
import io.fitplatform.shared.resources.profile_units_and_time
import io.fitplatform.shared.resources.profile_weight
import io.fitplatform.shared.resources.unit_cm
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private enum class ProfileChoice { NAME, SEX, BIRTH_DATE, HEIGHT, WEIGHT, MAX_HR, RESTING_HR, TIME_ZONE }

/** You, and how the app behaves for you. What is picked is saved right away. */
@Composable
fun ProfileScreen(onBack: () -> Unit, onOpenAccount: () -> Unit) {
    val vm = koinViewModel<ProfileViewModel>()
    val garmin = koinViewModel<GarminViewModel>()
    val intervals = koinViewModel<IntervalsViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var choice by remember { mutableStateOf<ProfileChoice?>(null) }

    // Re-fetch whenever the screen comes back to the foreground, so edits made on
    // another device show up without restarting the app.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        garmin.refresh()
        intervals.refresh()
        onPauseOrDispose { }
    }

    val form = s.form
    FitPage(
        top = { Streets(Modifier.fillMaxWidth().height(pageTopPadding() + 96.dp + PanelOverlap)) },
        bar = { BackButton(onBack) },
        refreshing = s.refreshing && form != null,
        onRefresh = {
            vm.refresh()
            garmin.refresh()
            intervals.refresh()
        },
        scrolledTitle = form?.displayName?.trim(),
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
        part(key = "who") { Who(form.displayName, s) }
        part(key = "message") {
            s.message?.takeIf { s.messageIsError }?.let { MessageBanner(it.resolve(), Modifier.padding(top = 14.dp), isError = true, tag = TestTags.MESSAGE) }
            if (s.dirty && !s.saving) {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitPrimaryButton(stringResource(Res.string.profile_save_changes), vm::save, Modifier.weight(1f).testTag(TestTags.SAVE_PROFILE))
                    FitSecondaryButton(stringResource(Res.string.profile_discard), vm::discardChanges)
                }
            }
        }
        part(key = "garmin", top = 18.dp) { GarminCard(garmin) }
        part(key = "intervals", top = 10.dp) { IntervalsCard(intervals) }
        part(key = "heart", top = 28.dp) {
            SectionTitle(stringResource(Res.string.profile_heart_rate))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeartRate(form.maxHr, stringResource(Res.string.profile_hr_highest), s.profile?.maxHrSource, Modifier.weight(1f)) { choice = ProfileChoice.MAX_HR }
                HeartRate(form.restingHr, stringResource(Res.string.profile_hr_resting), s.profile?.restingHrSource, Modifier.weight(1f)) { choice = ProfileChoice.RESTING_HR }
            }
            listOf("maxHr", "restingHr").forEach { f -> errors[f]?.let { FieldError(it.resolve()) } }
        }
        part(key = "about", top = 28.dp) {
            SectionTitle(stringResource(Res.string.profile_about_you))
            val none = stringResource(Res.string.profile_not_set)
            val cm = stringResource(Res.string.unit_cm)
            val kg = stringResource(Res.string.unit_kg)
            RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.profile_name), value = form.displayName, onClick = { choice = ProfileChoice.NAME }) },
                    { FitRow(stringResource(Res.string.profile_sex), value = sexName(form.sex), onClick = { choice = ProfileChoice.SEX }) },
                    {
                        val born = runCatching { LocalDate.parse(form.birthDate) }.getOrNull()
                        FitRow(stringResource(Res.string.profile_birth_date), value = born?.let { Dates.dayMonthYear(it).resolve() } ?: none, onClick = { choice = ProfileChoice.BIRTH_DATE })
                    },
                    { FitRow(stringResource(Res.string.profile_height), value = form.heightCm.ifBlank { null }?.let { "$it $cm" } ?: none, onClick = { choice = ProfileChoice.HEIGHT }) },
                    { FitRow(stringResource(Res.string.profile_weight), Modifier.testTag(TestTags.WEIGHT), value = form.weightKg.ifBlank { null }?.let { "$it $kg" } ?: none, onClick = { choice = ProfileChoice.WEIGHT }) },
                ),
            )
            listOf("displayName", "birthDate", "heightCm", "weightKg").forEach { f -> errors[f]?.let { FieldError(it.resolve()) } }
        }
        part(key = "rest", top = 28.dp) {
            SectionTitle(stringResource(Res.string.profile_rest_days))
            val names = (1..7).map { TrainingFormat.dayName(it).resolve() }
            DayPicker(names.map { it.take(1) }, names, form.restDays, { day -> vm.pick { copy(restDays = if (day in restDays) restDays - day else restDays + day) } })
            errors["preferredRestDays"]?.let { FieldError(it.resolve()) }
        }
        part(key = "shoes", top = 28.dp) { ShoesPart(form.unitSystem) }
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
                    { FitRow(stringResource(Res.string.profile_time_zone), value = zoneCity(form.timezone), onClick = { choice = ProfileChoice.TIME_ZONE }) },
                ),
            )
            errors["timezone"]?.let { FieldError(it.resolve()) }
        }
        // Exporting, signing out and deleting the account are on a page of their own.
        part(key = "account", top = 28.dp) {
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
    }

    if (form != null) ProfileSheets(choice, form, vm) { choice = null }
}

@Composable
private fun SignOut(vm: ProfileViewModel) =
    FitSecondaryButton(stringResource(Res.string.profile_sign_out), vm::signOut, Modifier.fillMaxWidth().testTag(TestTags.SIGN_OUT), icon = FitIcons.SignOut)

/** Your initials over the panel's edge, your name, and under it your address or how saving went. */
@Composable
private fun Who(name: String, s: ProfileUiState) {
    Box(Modifier.height(6.dp).clearAndSetSemantics { }) {
        Box(
            Modifier.wrapContentSize(Alignment.BottomStart, unbounded = true).size(88.dp).background(FitColors.Accent, CircleShape).border(5.dp, FitColors.Ground, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text(initials(name), style = MaterialTheme.typography.headlineMedium, color = FitColors.OnAccent) }
    }
    Text(name, Modifier.padding(top = 14.dp).testTag(TestTags.SCREEN_TITLE).semantics { heading() }, style = headlineFor(name))
    val done = s.message?.takeIf { !s.messageIsError }
    val line = when {
        s.saving -> stringResource(Res.string.profile_saving)
        done != null -> done.resolve()
        else -> s.profile?.email.orEmpty()
    }
    Text(
        line,
        (if (done != null) Modifier.testTag(TestTags.MESSAGE) else Modifier).semantics { if (s.saving || done != null) liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
    )
}

@Composable
private fun HeartRate(value: String, name: String, source: ValueSource?, modifier: Modifier, onClick: () -> Unit) {
    FitCard(modifier, onClick = onClick, padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.headlineLarge)
        Text(name, style = MaterialTheme.typography.titleSmall)
        Text(sourceLabel(source), style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
    }
}

@Composable
internal fun sexName(sex: Sex): String = stringResource(
    when (sex) {
        Sex.FEMALE -> Res.string.profile_sex_female
        Sex.MALE -> Res.string.profile_sex_male
        Sex.OTHER -> Res.string.profile_sex_other
        Sex.UNSPECIFIED -> Res.string.profile_not_set
    },
)

/** "Europe/Belgrade" is "Belgrade", "America/Argentina/Buenos_Aires" "Buenos Aires". */
internal fun zoneCity(id: String): String = id.substringAfterLast('/').replace('_', ' ')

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
private fun ProfileSheets(choice: ProfileChoice?, form: ProfileForm, vm: ProfileViewModel, onDismiss: () -> Unit) {
    when (choice) {
        null -> Unit
        ProfileChoice.NAME -> NameSheet(form.displayName, { v -> vm.pick { copy(displayName = v) } }, onDismiss)
        ProfileChoice.SEX -> SexSheet(form.sex, { v -> vm.pick { copy(sex = v) } }, onDismiss)
        ProfileChoice.BIRTH_DATE -> BirthDateSheet(runCatching { LocalDate.parse(form.birthDate) }.getOrNull(), { v -> vm.pick { copy(birthDate = v?.toString().orEmpty()) } }, onDismiss)
        ProfileChoice.HEIGHT -> NumberSheet(
            stringResource(Res.string.profile_height), form.heightCm, 120..220, 175, stringResource(Res.string.unit_cm), tenths = false, { v -> vm.pick { copy(heightCm = v) } }, onDismiss,
        )
        ProfileChoice.WEIGHT -> NumberSheet(
            stringResource(Res.string.profile_weight), form.weightKg, 30..200, 70, stringResource(Res.string.unit_kg), tenths = true, { v -> vm.pick { copy(weightKg = v) } }, onDismiss,
        )
        ProfileChoice.MAX_HR -> NumberSheet(
            stringResource(Res.string.profile_max_hr), form.maxHr, 100..230, 190, null, tenths = false, { v -> vm.pick { copy(maxHr = v) } }, onDismiss,
        )
        ProfileChoice.RESTING_HR -> NumberSheet(
            stringResource(Res.string.profile_resting_hr), form.restingHr, 25..120, 60, null, tenths = false, { v -> vm.pick { copy(restingHr = v) } }, onDismiss,
        )
        ProfileChoice.TIME_ZONE -> TimeZoneSheet(form.timezone, { v -> vm.pick { copy(timezone = v) } }, onDismiss)
    }
}
