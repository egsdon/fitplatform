package io.fitplatform.shared.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Profile's morning reminder: saved on the phone at once, and the notifications set again to match. */
class ReminderViewModel(private val settings: ReminderSettings, private val reminders: MorningReminders) : ViewModel() {
    private val _state = MutableStateFlow(settings.read())
    val state: StateFlow<MorningReminder> = _state.asStateFlow()

    fun setOn(on: Boolean) = save { copy(on = on) }

    fun setTime(minuteOfDay: Int) = save { copy(minuteOfDay = minuteOfDay.coerceIn(0, 24 * 60 - 1)) }

    private fun save(block: MorningReminder.() -> MorningReminder) {
        _state.update { it.block() }
        settings.save(_state.value)
        viewModelScope.launch { reminders.refreshQuietly() }
    }
}
