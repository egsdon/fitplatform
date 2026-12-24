package io.fitplatform.shared.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.data.auth.SessionManager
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
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.designsystem.part
import io.fitplatform.domain.SessionState
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.WorkoutDrafts
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.ZonesCard
import io.fitplatform.shared.friends.Counts
import io.fitplatform.shared.friends.FindPeopleViewModel
import io.fitplatform.shared.friends.PersonViewModel
import io.fitplatform.shared.gym.GymViewModel
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.plus.PlusCard
import io.fitplatform.shared.rank.BestEverPart
import io.fitplatform.shared.rank.RankCard
import io.fitplatform.shared.rank.RankViewModel
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.friends_title
import io.fitplatform.shared.resources.gym_title
import io.fitplatform.shared.resources.paces_from_runs
import io.fitplatform.shared.resources.people_asking
import io.fitplatform.shared.resources.people_find
import io.fitplatform.shared.resources.photo_change
import io.fitplatform.shared.resources.photo_gallery
import io.fitplatform.shared.resources.photo_remove
import io.fitplatform.shared.resources.photo_take
import io.fitplatform.shared.resources.plan_pace_easy
import io.fitplatform.shared.resources.plan_pace_intervals
import io.fitplatform.shared.resources.plan_pace_tempo
import io.fitplatform.shared.resources.plan_your_paces
import io.fitplatform.shared.resources.plus_unlock
import io.fitplatform.shared.resources.profile_about_you
import io.fitplatform.shared.resources.profile_birth_date
import io.fitplatform.shared.resources.profile_discard
import io.fitplatform.shared.resources.profile_heart_rate
import io.fitplatform.shared.resources.profile_height
import io.fitplatform.shared.resources.profile_hr_highest
import io.fitplatform.shared.resources.profile_hr_resting
import io.fitplatform.shared.resources.profile_max_hr
import io.fitplatform.shared.resources.profile_name
import io.fitplatform.shared.resources.profile_not_loaded
import io.fitplatform.shared.resources.profile_not_set
import io.fitplatform.shared.resources.profile_photo
import io.fitplatform.shared.resources.profile_rest_days
import io.fitplatform.shared.resources.profile_resting_hr
import io.fitplatform.shared.resources.profile_save_changes
import io.fitplatform.shared.resources.profile_saved
import io.fitplatform.shared.resources.profile_sex
import io.fitplatform.shared.resources.profile_sex_female
import io.fitplatform.shared.resources.profile_sex_male
import io.fitplatform.shared.resources.profile_sex_other
import io.fitplatform.shared.resources.profile_source_entered
import io.fitplatform.shared.resources.profile_source_estimated
import io.fitplatform.shared.resources.profile_source_measured
import io.fitplatform.shared.resources.profile_source_not_set
import io.fitplatform.shared.resources.profile_weight
import io.fitplatform.shared.resources.profile_zones
import io.fitplatform.shared.resources.rank_yours
import io.fitplatform.shared.resources.settings_title
import io.fitplatform.shared.resources.tab_me
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.PageTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.loadingPart
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class ProfileChoice { NAME, SEX, BIRTH_DATE, HEIGHT, WEIGHT, MAX_HR, RESTING_HR }

/** You: your picture, your name, your body, the days you rest and the shoes you run in. Nothing changes until Save. */
@Composable
fun ProfileScreen(onBack: () -> Unit, onOpenSettings: () -> Unit, onOpenPlus: () -> Unit, onOpenRank: () -> Unit, onOpenFriends: () -> Unit, onFindPeople: () -> Unit, onOpenPeople: (id: String, followers: Boolean) -> Unit, onOpenGym: () -> Unit, onOpenActivity: (String) -> Unit) {
    val gym by koinViewModel<GymViewModel>().state.collectAsStateWithLifecycle()
    val ranks = koinViewModel<RankViewModel>()
    val rank by ranks.now.collectAsStateWithLifecycle()
    val best by ranks.best.collectAsStateWithLifecycle()
    val locked by koinInject<PlusBook>().locked.collectAsStateWithLifecycle()
    val vm = koinViewModel<ProfileViewModel>()
    val photos = koinViewModel<PhotoViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    val p by photos.state.collectAsStateWithLifecycle()
    var choice by remember { mutableStateOf<ProfileChoice?>(null) }
    var changePhoto by remember { mutableStateOf(false) }
    val picker = rememberPhotoPicker(onPicked = photos::picked, onError = photos::failed)
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        photos.refresh()
        onPauseOrDispose { }
    }

    val saved = s.message?.takeIf { !s.messageIsError && !s.dirty && !s.saving }
    LaunchedEffect(saved) {
        if (saved != null) {
            delay(SAVED_SHOWS_MS)
            vm.dismissMessage()
        }
    }

    val myId = (koinInject<SessionManager>().state.value as? SessionState.SignedIn)?.userId.orEmpty()
    val meVm = koinViewModel<PersonViewModel>(key = "me") { parametersOf(myId) }
    val mine by meVm.state.collectAsStateWithLifecycle()
    val peopleVm = koinViewModel<FindPeopleViewModel>()
    val people by peopleVm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        meVm.refresh()
        peopleVm.refresh()
        onPauseOrDispose { }
    }
    val form = s.form
    Box(Modifier.fillMaxSize()) {
        FitPage(
            sky = true,
            top = {
                // The picture stands on the page's ground, half in the sky.
                SkyTop(room = 178.dp, ground = { if (form != null) Picture(form.displayName, p, Modifier.align(Alignment.BottomCenter)) { changePhoto = true } })
            },
            bar = {
                BackButton(onBack)
                PageTitle(stringResource(Res.string.tab_me))
                RoundButton(FitIcons.Settings, stringResource(Res.string.settings_title), onOpenSettings, Modifier.testTag(TestTags.OPEN_SETTINGS))
            },
            refreshing = s.refreshing && form != null,
            onRefresh = {
                vm.refresh()
                photos.refresh()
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
                }
                return@FitPage
            }
            val errors = s.fieldErrors
            part(key = "who") {
                Text(
                    form.displayName, Modifier.fillMaxWidth().testTag(TestTags.SCREEN_TITLE).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center,
                )
            }
            mine.page?.let { me -> part(key = "counts", top = 10.dp) { Counts(me) { followers -> onOpenPeople(me.person.id, followers) } } }
            if (locked) part(key = "rank", top = 16.dp) {
                RowsCard(listOf { FitRow(stringResource(Res.string.rank_yours), Modifier.testTag(TestTags.OPEN_RANK), remark = stringResource(Res.string.plus_unlock), icon = FitIcons.Lock, onClick = onOpenRank) })
            } else rank?.let { part(key = "rank", top = 16.dp) { RankCard(it, onOpenRank) } }
            part(key = "plus", top = 10.dp) { PlusCard(onOpenPlus) }
            part(key = "friends", top = 10.dp) { RowsCard(
                listOf(
                    { FitRow(stringResource(Res.string.friends_title), Modifier.testTag(TestTags.OPEN_FRIENDS), onClick = onOpenFriends) },
                    {
                        val asking = people.requests.size
                        FitRow(
                            stringResource(Res.string.people_find), Modifier.testTag(TestTags.FIND_PEOPLE), onClick = onFindPeople,
                            remark = if (asking == 0) null else pluralStringResource(Res.plurals.people_asking, asking, asking),
                        )
                    },
                ),
            ) }
            best?.let { part(key = "best", top = 28.dp) { BestEverPart(it, rank?.best.takeIf { !locked }, form.unitSystem, onOpenRank, onOpenActivity) } }
            part(key = "message") {
                (p.error ?: s.message?.takeIf { s.messageIsError && !s.dirty })?.let { MessageBanner(it.resolve(), Modifier.padding(top = 14.dp), isError = true, tag = TestTags.MESSAGE) }
            }
            part(key = "heart", top = 28.dp) {
                SectionTitle(stringResource(Res.string.profile_heart_rate))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeartRate(form.maxHr, stringResource(Res.string.profile_hr_highest), s.profile?.maxHrSource, Modifier.weight(1f)) { choice = ProfileChoice.MAX_HR }
                    HeartRate(form.restingHr, stringResource(Res.string.profile_hr_resting), s.profile?.restingHrSource, Modifier.weight(1f)) { choice = ProfileChoice.RESTING_HR }
                }
                listOf("maxHr", "restingHr").forEach { f -> errors[f]?.let { FieldError(it.resolve()) } }
            }
            s.running?.heartRate?.takeIf { it.isNotEmpty() }?.let { zones ->
                part(key = "zones", top = 28.dp) {
                    SectionTitle(stringResource(Res.string.profile_zones), remark = stringResource(Res.string.unit_bpm))
                    ZonesCard(zones)
                }
            }
            s.running?.paces?.let { paces -> part(key = "paces", top = 28.dp) { Paces(paces, form.unitSystem) } }
            // Only for who trains strength: anyone else has nothing there.
            if (gym.latest.isNotEmpty()) part(key = "gym", top = 28.dp) { RowsCard(listOf { FitRow(stringResource(Res.string.gym_title), Modifier.testTag(TestTags.OPEN_GYM), icon = FitIcons.Dumbbell, onClick = onOpenGym) }) }
            part(key = "about", top = 28.dp) {
                SectionTitle(stringResource(Res.string.profile_about_you))
                val none = stringResource(Res.string.profile_not_set)
                RowsCard(
                    listOf(
                        { FitRow(stringResource(Res.string.profile_name), value = form.displayName, onClick = { choice = ProfileChoice.NAME }) },
                        { FitRow(stringResource(Res.string.profile_sex), value = sexName(form.sex), onClick = { choice = ProfileChoice.SEX }) },
                        {
                            val born = runCatching { LocalDate.parse(form.birthDate) }.getOrNull()
                            FitRow(stringResource(Res.string.profile_birth_date), value = born?.let { Dates.dayMonthYear(it).resolve() } ?: none, onClick = { choice = ProfileChoice.BIRTH_DATE })
                        },
                        { FitRow(stringResource(Res.string.profile_height), value = BodyUnits.heightOf(form.heightCm, form.unitSystem)?.resolve() ?: none, onClick = { choice = ProfileChoice.HEIGHT }) },
                        { FitRow(stringResource(Res.string.profile_weight), Modifier.testTag(TestTags.WEIGHT), value = BodyUnits.weightOf(form.weightKg, form.unitSystem)?.resolve() ?: none, onClick = { choice = ProfileChoice.WEIGHT }) },
                    ),
                )
                listOf("displayName", "birthDate", "heightCm", "weightKg").forEach { f -> errors[f]?.let { FieldError(it.resolve()) } }
            }
            part(key = "rest", top = 28.dp) {
                SectionTitle(stringResource(Res.string.profile_rest_days))
                val names = (1..7).map { TrainingFormat.dayName(it).resolve() }
                DayPicker(names.map { it.take(1) }, names, form.restDays, { day -> vm.edit { copy(restDays = if (day in restDays) restDays - day else restDays + day) } })
                errors["preferredRestDays"]?.let { FieldError(it.resolve()) }
            }
            // Room for the last of the page above the bar that saves.
            if (s.dirty) part(key = "save-room") { Spacer(Modifier.height(80.dp)) }
        }
        SaveBar(s, saved, vm, Modifier.align(Alignment.BottomCenter))
    }

    if (form != null) ProfileSheets(choice, form, vm) { choice = null }
    if (changePhoto) PhotoSheet(picker, p.photo != null, photos::remove) { changePhoto = false }
    p.cropping?.let { picture -> PhotoCropDialog(picture, onUse = { crop -> photos.use { cropped(picture, crop) } }, onCancel = photos::cancelCrop) }
}

/** How long "Profile saved." stays. */
private const val SAVED_SHOWS_MS = 4000L

/** At the bottom while something isn't saved yet: Save and Discard, and what went wrong. Then, for a moment, that it is saved. */
@Composable
private fun SaveBar(s: ProfileUiState, saved: UiText?, vm: ProfileViewModel, modifier: Modifier) {
    AnimatedVisibility(s.form != null && (s.dirty || saved != null), modifier, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
        Column(
            Modifier.fillMaxWidth().background(FitColors.Ground).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (s.dirty) {
                s.message?.takeIf { s.messageIsError }?.let { MessageBanner(it.resolve(), Modifier.padding(bottom = 10.dp), isError = true, tag = TestTags.MESSAGE) }
                Row(Modifier.widthIn(max = 720.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitPrimaryButton(stringResource(Res.string.profile_save_changes), vm::save, Modifier.weight(1f).testTag(TestTags.SAVE_PROFILE), loading = s.saving)
                    FitSecondaryButton(stringResource(Res.string.profile_discard), vm::discardChanges, enabled = !s.saving)
                }
            } else {
                Text(
                    stringResource(Res.string.profile_saved),
                    Modifier.padding(vertical = 10.dp).testTag(TestTags.MESSAGE).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }
}

/** Your picture with its camera button. */
@Composable
private fun Picture(name: String, p: PhotoState, modifier: Modifier, onChange: () -> Unit) {
    val change = stringResource(Res.string.photo_change)
    Box(
        modifier.testTag(TestTags.CHANGE_PHOTO).clickable(remember { MutableInteractionSource() }, indication = null, enabled = !p.saving, role = Role.Button, onClick = onChange)
            .semantics { contentDescription = change },
    ) {
        Avatar(name, p.photo, 128.dp, Modifier.border(5.dp, FitColors.Ground, CircleShape))
        Box(Modifier.align(Alignment.BottomEnd).size(40.dp).background(FitColors.White, CircleShape), contentAlignment = Alignment.Center) {
            if (p.saving) {
                CircularProgressIndicator(Modifier.size(20.dp), color = FitColors.Ground, strokeWidth = 2.dp)
            } else {
                Icon(FitIcons.Camera, null, Modifier.size(22.dp), tint = FitColors.Ground)
            }
        }
    }
}

@Composable
private fun PhotoSheet(picker: PhotoPicker, had: Boolean, onRemove: () -> Unit, onDismiss: () -> Unit) {
    FitSheet(title = stringResource(Res.string.profile_photo), onDismiss = onDismiss) { sheet ->
        RowsCard(
            listOfNotNull(
                picker.fromCamera?.let { open ->
                    @Composable { FitRow(stringResource(Res.string.photo_take), icon = FitIcons.Camera, onClick = { sheet.close(open) }) }
                },
                @Composable { FitRow(stringResource(Res.string.photo_gallery), icon = FitIcons.Picture, onClick = { sheet.close(picker.fromGallery) }) },
                if (had) {
                    @Composable { FitRow(stringResource(Res.string.photo_remove), icon = FitIcons.Close, onClick = { sheet.close(onRemove) }) }
                } else {
                    null
                },
            ),
        )
    }
}

/** "Edon Idrizi" is "EI". */
internal fun initials(name: String): String {
    val words = name.split(' ').filter { it.isNotBlank() }
    return listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()).joinToString("") { it.take(1).uppercase() }
}

@Composable
private fun HeartRate(value: String, name: String, source: ValueSource?, modifier: Modifier, onClick: () -> Unit) {
    // Measured ones come from Garmin and follow it: there is nothing to change here.
    FitCard(modifier, onClick = onClick.takeIf { source != ValueSource.MEASURED }, padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.headlineLarge)
        Text(name, style = MaterialTheme.typography.titleSmall)
        Text(sourceLabel(source), style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
    }
}

/** What easy, tempo and fast are for you now. */
@Composable
private fun Paces(paces: PlanPacesDto, units: UnitSystem) {
    SectionTitle(stringResource(Res.string.plan_your_paces), remark = WorkoutWords.paceUnit(Sport.RUNNING, units).resolve())
    StatGrid(
        listOf(
            StatValue(WorkoutDrafts.paceText(paces.easySecondsPerKm, units), stringResource(Res.string.plan_pace_easy)),
            StatValue(WorkoutDrafts.paceText(paces.tempoSecondsPerKm, units), stringResource(Res.string.plan_pace_tempo)),
            StatValue(WorkoutDrafts.paceText(paces.intervalSecondsPerKm, units), stringResource(Res.string.plan_pace_intervals)),
        ),
    )
    SmallNote(stringResource(Res.string.paces_from_runs), Modifier.padding(top = 12.dp))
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
        ProfileChoice.NAME -> NameSheet(form.displayName, { v -> vm.edit { copy(displayName = v) } }, onDismiss)
        ProfileChoice.SEX -> SexSheet(form.sex, { v -> vm.edit { copy(sex = v) } }, onDismiss)
        ProfileChoice.BIRTH_DATE -> BirthDateSheet(runCatching { LocalDate.parse(form.birthDate) }.getOrNull(), { v -> vm.edit { copy(birthDate = v?.toString().orEmpty()) } }, onDismiss)
        ProfileChoice.HEIGHT -> HeightSheet(form.heightCm, form.unitSystem, { v -> vm.edit { copy(heightCm = v) } }, onDismiss)
        ProfileChoice.WEIGHT -> WeightSheet(form.weightKg, form.unitSystem, { v -> vm.edit { copy(weightKg = v) } }, onDismiss)
        ProfileChoice.MAX_HR -> NumberSheet(
            stringResource(Res.string.profile_max_hr), form.maxHr, 100..230, 190, null, tenths = false, { v -> vm.edit { copy(maxHr = v) } }, onDismiss,
        )
        ProfileChoice.RESTING_HR -> NumberSheet(
            stringResource(Res.string.profile_resting_hr), form.restingHr, 25..120, 60, null, tenths = false, { v -> vm.edit { copy(restingHr = v) } }, onDismiss,
        )
    }
}
