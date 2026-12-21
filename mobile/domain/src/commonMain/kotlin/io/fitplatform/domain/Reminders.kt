package io.fitplatform.domain

/** The morning reminder: off, or on at a time of day (minutes after midnight, on the phone's clock). */
data class MorningReminder(val on: Boolean = false, val minuteOfDay: Int = DEFAULT_MINUTE) {
    companion object {
        const val DEFAULT_MINUTE = 7 * 60
    }
}

/** Kept on this phone only: each phone reminds on its own. */
interface ReminderSettings {
    fun read(): MorningReminder
    fun save(reminder: MorningReminder)
}
