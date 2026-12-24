package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.domain.HourSettings

class HourSettingsImpl(private val settings: Settings) : HourSettings {
    override var twentyFour: Boolean?
        get() = settings.getBooleanOrNull(KEY)
        set(value) = if (value == null) settings.remove(KEY) else settings.putBoolean(KEY, value)

    private companion object {
        const val KEY = "hours_24"
    }
}
