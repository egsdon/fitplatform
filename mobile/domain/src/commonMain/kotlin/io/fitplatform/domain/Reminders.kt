package io.fitplatform.domain

import kotlin.time.Instant

/** The morning reminder: off, or on at a time of day (minutes after midnight, on the phone's clock). */
data class MorningReminder(val on: Boolean = false, val minuteOfDay: Int = DEFAULT_MINUTE) {
    companion object {
        const val DEFAULT_MINUTE = 7 * 60
    }
}

/** The other notifications: a note when a new run comes in, and Monday's look back at last week. */
data class RunNewsSettings(val afterRun: Boolean = false, val weekly: Boolean = false)

/** Kept on this phone only: each phone reminds on its own. */
interface ReminderSettings {
    fun read(): MorningReminder
    fun save(reminder: MorningReminder)

    fun readNews(): RunNewsSettings = RunNewsSettings()
    fun saveNews(news: RunNewsSettings) {}

    /** When the newest activity already seen started, in the app or in a note; null before the first look. */
    fun seenUpTo(): Instant? = null
    fun seen(upTo: Instant?) {}

    /** The trophies already seen on their page, by name; the others are new. */
    fun trophiesSeen(): Set<String> = emptySet()
    fun seeTrophies(names: Set<String>) {}
}
