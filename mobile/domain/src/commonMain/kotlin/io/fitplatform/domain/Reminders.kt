package io.fitplatform.domain

import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** The morning reminder: off, or on at a time of day (minutes after midnight, on the phone's clock). */
data class MorningReminder(val on: Boolean = false, val minuteOfDay: Int = DEFAULT_MINUTE) {
    companion object {
        const val DEFAULT_MINUTE = 7 * 60
    }
}

/** How the notifications talk. */
enum class NoteStyle { PLAIN, FUNNY, ROAST }

/** The other notifications: a note when a new run comes in, Monday's look back at last week, and a nudge after a skipped run. */
data class RunNewsSettings(
    val afterRun: Boolean = false,
    val weekly: Boolean = false,
    /** The evening of a run day not run yet, and after some days without a run. */
    val skipped: Boolean = false,
    /** When your rival gets ahead of you this week. */
    val rival: Boolean = false,
    /** When someone in town takes one of your streets. */
    val streets: Boolean = false,
    /** On your birthday, and on friends' who share theirs. */
    val birthdays: Boolean = false,
    /** When someone follows you or asks to; on until switched off. */
    val follows: Boolean = true,
    /** Of all of them, the morning's too. */
    val style: NoteStyle = NoteStyle.PLAIN,
)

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

    /** How many steps up the ladder of ranks were seen; 0 for none. */
    fun rankSeen(): Int = 0
    fun seeRank(steps: Int) {}

    /** How the week against the rival stood when last looked at, in the app or for a note. */
    fun rivalSeen(): String? = null
    fun seeRival(standing: String?) {}

    /** The streets that were yours when last looked at, and when that was; null before the first look. */
    fun streetsSeen(): String? = null
    fun seeStreets(standing: String?) {}

    /** The day whose easy-day card was turned over. */
    fun easyCardTurned(): LocalDate? = null
    fun turnEasyCard(day: LocalDate?) {}

    /** A new account is still to be asked what it is here for. */
    fun welcomeDue(): Boolean = false
    fun setWelcomeDue(due: Boolean) {}

    /** The version of the terms whoever is signed in agreed to, as far as this phone knows. */
    fun termsAgreed(): Int = 0
    fun setTermsAgreed(version: Int) {}

    /** The year whose video was opened from Home. */
    fun yearSeen(): Int? = null
    fun seeYear(year: Int?) {}

    /** The first day of the season whose end was looked at last. */
    fun seasonSeen(): LocalDate? = null
    fun seeSeason(start: LocalDate?) {}

    /** What was told about birthdays today, each thing by a name of its own. */
    fun birthdaysTold(): Set<String> = emptySet()
    fun tellBirthdays(told: Set<String>) {}

    /** Whether the phone was asked to allow notes about followers. */
    fun followsAsked(): Boolean = true
    fun askFollows(asked: Boolean) {}

    /** Those who asked to follow you, or do, and were told about, by id. */
    fun followsTold(): Set<String> = emptySet()
    fun tellFollows(told: Set<String>) {}

    /** The Monday of the week that was looked back at last. */
    fun weekSeen(): LocalDate? = null
    fun seeWeek(monday: LocalDate?) {}

    /** When the newest activity from a watch that was greeted had ended; null before the first look. */
    fun arrivalsGreeted(): Instant? = null
    fun greetArrivals(upTo: Instant?) {}

    /** The same for the feed, whose tab counts those not looked at. */
    fun arrivalsInFeed(): Instant? = null
    fun seeArrivalsInFeed(upTo: Instant?) {}

    /** The message for everyone that was closed here last. */
    fun messageSeen(): String? = null
    fun seeMessage(id: String?) = Unit

    /** The present of Plus that was seen here. */
    fun giftSeen(): String? = null
    fun seeGift(gift: String?) = Unit

    /** When the free trial of Plus ends; null without one. */
    fun trialEnds(): Instant? = null
    fun setTrialEnds(at: Instant?) = Unit
}
