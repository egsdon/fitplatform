package io.fitplatform.shared.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Profile's notifications: saved on the phone at once, and the scheduled ones set again to match. */
class ReminderViewModel(private val settings: ReminderSettings, private val reminders: MorningReminders) : ViewModel() {
    private val _state = MutableStateFlow(settings.read())
    val state: StateFlow<MorningReminder> = _state.asStateFlow()
    private val _news = MutableStateFlow(settings.readNews())
    val news: StateFlow<RunNewsSettings> = _news.asStateFlow()

    /** The morning of a run day, and the evening when it is still to do. */
    fun setOn(on: Boolean) {
        save { copy(on = on) }
        saveNews { copy(skipped = on) }
    }

    fun setTime(minuteOfDay: Int) = save { copy(minuteOfDay = minuteOfDay.coerceIn(0, 24 * 60 - 1)) }

    /** Each run that comes in, and the week on Monday. */
    fun setAfterRun(on: Boolean) = saveNews { copy(afterRun = on, weekly = on) }

    fun setStreets(on: Boolean) = saveNews { copy(streets = on) }

    fun setFollows(on: Boolean) = saveNews { copy(follows = on) }

    /** True the first time only. */
    fun followsToAsk(): Boolean = (_news.value.follows && !settings.followsAsked()).also { settings.askFollows(true) }

    fun setStyle(style: NoteStyle) = saveNews { copy(style = style) }

    private fun save(block: MorningReminder.() -> MorningReminder) {
        _state.update { it.block() }
        settings.save(_state.value)
        viewModelScope.launch { reminders.refreshQuietly() }
    }

    private fun saveNews(block: RunNewsSettings.() -> RunNewsSettings) {
        _news.update { it.block() }
        settings.saveNews(_news.value)
        viewModelScope.launch { reminders.refreshQuietly() }
    }
}
