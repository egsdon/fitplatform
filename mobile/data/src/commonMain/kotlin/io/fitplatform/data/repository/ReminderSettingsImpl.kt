package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.ReminderSettings

class ReminderSettingsImpl(private val settings: Settings) : ReminderSettings {
    override fun read() = MorningReminder(
        on = settings.getBoolean(ON, false),
        minuteOfDay = settings.getInt(MINUTE, MorningReminder.DEFAULT_MINUTE).coerceIn(0, 24 * 60 - 1),
    )

    override fun save(reminder: MorningReminder) {
        settings.putBoolean(ON, reminder.on)
        settings.putInt(MINUTE, reminder.minuteOfDay)
    }

    private companion object {
        const val ON = "morning_reminder_on"
        const val MINUTE = "morning_reminder_minute"
    }
}
