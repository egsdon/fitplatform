package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitTextButton
import io.fitplatform.domain.IntervalsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.inYourLanguage
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.garmin_blocked
import io.fitplatform.shared.resources.garmin_sent
import io.fitplatform.shared.resources.garmin_sent_with_plan
import io.fitplatform.shared.resources.garmin_take_off
import io.fitplatform.shared.resources.intervals_next_days
import io.fitplatform.shared.resources.watch_one_left
import io.fitplatform.shared.ui.TestTags
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

data class GarminSendingState(
    /** Null until it is known: then nothing is offered. */
    val status: IntervalsDto? = null,
    /** Nothing was heard yet: which button to show isn't known. */
    val asking: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val connected: Boolean get() = status?.connected == true

    /** The server can send, once it is set up. */
    val canSetUp: Boolean get() = status?.available == true && !connected

    /** intervals.icu keeps what is sent from going on to Garmin. */
    val blocked: Boolean get() = connected && status?.garminUpload == false

    /** One that can still be sent: from today on, and not skipped or done. */
    fun canSend(w: PlannedWorkout, today: LocalDate): Boolean = connected && w.status == ScheduledWorkoutStatus.PLANNED && w.scheduledOn >= today

    fun sent(planId: String): Boolean = status?.plans.orEmpty().contains(planId)

    fun sentAlone(w: PlannedWorkout): Boolean = status?.workouts.orEmpty().contains(w.id)

    fun sent(w: PlannedWorkout): Boolean = sentAlone(w) || w.planId?.let(::sent) == true
}

/** Sending a plan or a workout to Garmin, through intervals.icu, only when it is asked for. */
class GarminSendingViewModel(private val intervals: IntervalsRepository) : ViewModel() {
    private val _state = MutableStateFlow(GarminSendingState())
    val state: StateFlow<GarminSendingState> = _state.asStateFlow()

    init {
        viewModelScope.launch { intervals.known.collect { known -> _state.update { it.copy(status = known, asking = it.asking && known == null) } } }
        viewModelScope.launch {
            intervals.status()
            _state.update { it.copy(asking = false) }
        }
    }

    fun plan(id: String, send: Boolean) = ask { intervals.sendPlan(id, send) }

    fun workout(id: String, send: Boolean) = ask { intervals.sendWorkout(id, send) }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun ask(call: suspend () -> Outcome<IntervalsDto>) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = call()
            _state.update { s ->
                when (result) {
                    is Outcome.Success -> s.copy(busy = false, status = result.value, error = result.value.lastError?.inYourLanguage())
                    is Outcome.Failure -> s.copy(busy = false, error = result.error.userMessage())
                }
            }
        }
    }
}

/**
 * What was sent, and the way to take it off; without [onTakeOff] it went with its plan. While intervals.icu doesn't pass
 * it on, it says so, and a tap opens the setup.
 */
@Composable
internal fun SentToGarmin(garmin: GarminSendingState, onTakeOff: (() -> Unit)?, onSetUp: () -> Unit, modifier: Modifier = Modifier, plan: Boolean = false) {
    val busy = garmin.busy
    FitCard(modifier.testTag(TestTags.GARMIN_SENT), onClick = onSetUp.takeIf { garmin.blocked }) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(FitIcons.Watch, null, Modifier.size(22.dp), tint = FitColors.Accent)
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (garmin.blocked) Res.string.garmin_blocked else if (onTakeOff != null) Res.string.garmin_sent else Res.string.garmin_sent_with_plan), style = MaterialTheme.typography.titleMedium)
                if (plan || garmin.blocked) Text(stringResource(if (garmin.blocked) Res.string.watch_one_left else Res.string.intervals_next_days), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
            }
            if (onTakeOff != null) FitTextButton(stringResource(Res.string.garmin_take_off), { if (!busy) onTakeOff() }, Modifier.testTag(TestTags.GARMIN_TAKE_OFF))
        }
    }
}
