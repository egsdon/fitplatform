package io.fitplatform.shared.activities

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.shared.UiText
import io.fitplatform.shared.ui.messagePart
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.add_day
import io.fitplatform.shared.resources.add_distance
import io.fitplatform.shared.resources.add_gym
import io.fitplatform.shared.resources.add_no_points
import io.fitplatform.shared.resources.add_save
import io.fitplatform.shared.resources.add_start
import io.fitplatform.shared.resources.add_time
import io.fitplatform.shared.resources.add_title
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.record_ride
import io.fitplatform.shared.resources.record_run
import io.fitplatform.shared.resources.record_walk
import io.fitplatform.shared.resources.run_note
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.SkyTitle
import io.fitplatform.shared.ui.SkyTop
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPage
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.part
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.Dates
import io.fitplatform.shared.calendar.DistancePicker
import io.fitplatform.shared.calendar.TimeWheels
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.profile.DateWheels
import io.fitplatform.shared.reminders.ClockWheels
import io.fitplatform.shared.reminders.clockText
import io.fitplatform.shared.resources.Res
import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

data class AddActivityState(
    val sport: Sport = Sport.RUNNING,
    val day: LocalDate,
    /** The latest day there is. */
    val today: LocalDate,
    /** When it began, in minutes of the day. */
    val minute: Int,
    val seconds: Int = 1800,
    val meters: Int = 5000,
    val note: String = "",
    val units: UnitSystem = UnitSystem.METRIC,
    val busy: Boolean = false,
    val error: String? = null,
    val added: String? = null,
) {
    /** The gym has no distance. */
    val far: Boolean get() = sport != Sport.STRENGTH
}

/** A run that wasn't recorded, told by hand. */
class AddActivityViewModel(private val story: ActivityStoryRepository, profiles: ProfileRepository, clock: Clock = ServerClock, private val zone: TimeZone = TimeZone.currentSystemDefault()) : ViewModel() {
    private val _state = MutableStateFlow(
        // An hour ago, to the last five minutes.
        clock.now().toLocalDateTime(zone).let { now -> AddActivityState(day = now.date, today = now.date, minute = ((now.hour - 1).coerceAtLeast(0) * 60 + now.minute) / 5 * 5) },
    )
    val state: StateFlow<AddActivityState> = _state.asStateFlow()

    init {
        viewModelScope.launch { profiles.observe().collect { p -> if (p != null) _state.update { it.copy(units = p.unitSystem) } } }
    }

    fun set(change: AddActivityState.() -> AddActivityState) = _state.update { if (it.busy) it else it.change().copy(error = null) }

    fun save() {
        val s = _state.value
        if (s.busy) return
        _state.update { it.copy(busy = true, error = null) }
        val start = LocalDateTime(s.day, LocalTime(s.minute / 60, s.minute % 60)).toInstant(zone)
        viewModelScope.launch {
            val r = story.add(NewActivityRequest(s.sport, start, zone.offsetAt(start).totalSeconds, s.seconds, s.meters.toDouble().takeIf { s.far }, note = s.note.trim().ifEmpty { null }))
            _state.update {
                when (r) {
                    is Outcome.Success -> it.copy(busy = false, added = r.value.id)
                    is Outcome.Failure -> it.copy(busy = false, error = (r.error as? AppError.Validation)?.fieldErrors?.values?.firstOrNull() ?: r.error.userMessage())
                }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}

private enum class AddPick { DAY, START, TIME, DISTANCE }

@Composable
fun AddActivityScreen(onBack: () -> Unit, onAdded: (String) -> Unit) {
    val vm = koinViewModel<AddActivityViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()
    var pick by remember { mutableStateOf<AddPick?>(null) }
    LaunchedEffect(s.added) { s.added?.let(onAdded) }
    FitPage(sky = true, top = { SkyTop { SkyTitle(stringResource(Res.string.add_title)) } }, bar = { BackButton(onBack) }) {
        s.error?.let { messagePart(UiText.Plain(it), true, vm::dismissError) }
        part(key = "sport") {
            FitSegments(
                listOf(Sport.RUNNING to Res.string.record_run, Sport.WALKING to Res.string.record_walk, Sport.CYCLING to Res.string.record_ride, Sport.STRENGTH to Res.string.add_gym).map { (sport, name) -> sport to stringResource(name) },
                s.sport, { vm.set { copy(sport = it) } }, container = FitColors.Raised,
            )
        }
        part(key = "what", top = 16.dp) {
            RowsCard(
                listOfNotNull(
                    { FitRow(stringResource(Res.string.add_day), Modifier.testTag(TestTags.ADD_DAY), value = Dates.date(s.day, s.today.year).resolve(), onClick = { pick = AddPick.DAY }) },
                    { FitRow(stringResource(Res.string.add_start), value = clockText(s.minute), onClick = { pick = AddPick.START }) },
                    { FitRow(stringResource(Res.string.add_time), Modifier.testTag(TestTags.ADD_TIME), value = TrainingFormat.clock(s.seconds), onClick = { pick = AddPick.TIME }) },
                    if (!s.far) null else ({ FitRow(stringResource(Res.string.add_distance), Modifier.testTag(TestTags.ADD_DISTANCE), value = ActivityFormat.distanceShort(s.meters.toDouble(), s.units).resolve(), onClick = { pick = AddPick.DISTANCE }) }),
                ),
            )
        }
        part(key = "note", top = 16.dp) {
            FitTextField(s.note, { v -> vm.set { copy(note = v.take(ActivityChangeRequest.MAX_NOTE)) } }, stringResource(Res.string.run_note), Modifier.fillMaxWidth().testTag(TestTags.ADD_NOTE), maxLines = 4)
        }
        part(key = "save", top = 22.dp) {
            FitPrimaryButton(stringResource(Res.string.add_save), vm::save, Modifier.fillMaxWidth().testTag(TestTags.ADD_SAVE), enabled = s.seconds > 0 && (!s.far || s.meters > 0), loading = s.busy)
            SmallNote(stringResource(Res.string.add_no_points), Modifier.fillMaxWidth().padding(top = 12.dp), align = TextAlign.Center)
        }
    }
    when (pick) {
        AddPick.DAY -> {
            var day by remember { mutableStateOf(s.day) }
            val years = remember { (s.today.year - 20..s.today.year).toList() }
            Pick(stringResource(Res.string.add_day), Dates.date(day, s.today.year).resolve(), day <= s.today, { vm.set { copy(day = day) } }, { pick = null }) { DateWheels(day, years) { day = it } }
        }
        AddPick.START -> {
            var minute by remember { mutableStateOf(s.minute) }
            Pick(stringResource(Res.string.add_start), clockText(minute), true, { vm.set { copy(minute = minute) } }, { pick = null }) { ClockWheels(minute) { minute = it } }
        }
        AddPick.TIME -> {
            var seconds by remember { mutableStateOf(s.seconds) }
            Pick(stringResource(Res.string.add_time), TrainingFormat.clock(seconds), seconds > 0, { vm.set { copy(seconds = seconds) } }, { pick = null }) { TimeWheels(seconds, { seconds = it }, everySecond = true) }
        }
        AddPick.DISTANCE -> {
            var meters by remember { mutableStateOf(s.meters) }
            Pick(stringResource(Res.string.add_distance), ActivityFormat.distanceShort(meters.toDouble(), s.units).resolve(), meters > 0, { vm.set { copy(meters = meters) } }, { pick = null }) { DistancePicker(meters, s.sport, s.units) { meters = it } }
        }
        null -> Unit
    }
}

/** One value on wheels, in words on the button that takes it. */
@Composable
private fun Pick(title: String, words: String, ok: Boolean, onUse: () -> Unit, onDismiss: () -> Unit, wheels: @Composable () -> Unit) =
    FitSheet(
        title, onDismiss, draggable = false,
        buttons = { sheet -> FitPrimaryButton(stringResource(Res.string.pick_use, words), { sheet.close(onUse) }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = ok) },
    ) { wheels() }
