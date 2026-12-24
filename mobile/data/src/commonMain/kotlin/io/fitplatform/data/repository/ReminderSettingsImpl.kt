package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.domain.MorningReminder
import io.fitplatform.domain.NoteStyle
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.RunNewsSettings
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class ReminderSettingsImpl(private val settings: Settings) : ReminderSettings {
    override fun read() = MorningReminder(
        on = settings.getBoolean(ON, false),
        minuteOfDay = settings.getInt(MINUTE, MorningReminder.DEFAULT_MINUTE).coerceIn(0, 24 * 60 - 1),
    )

    override fun save(reminder: MorningReminder) {
        settings.putBoolean(ON, reminder.on)
        settings.putInt(MINUTE, reminder.minuteOfDay)
    }

    override fun readNews() = RunNewsSettings(
        afterRun = settings.getBoolean(AFTER_RUN, false),
        weekly = settings.getBoolean(WEEKLY, false),
        skipped = settings.getBoolean(SKIPPED, false),
        rival = settings.getBoolean(RIVAL, false),
        streets = settings.getBoolean(STREETS, false),
        birthdays = settings.getBoolean(BIRTHDAYS, false),
        follows = settings.getBoolean(FOLLOWS, true),
        style = settings.getStringOrNull(STYLE)?.let { saved -> NoteStyle.entries.firstOrNull { it.name == saved } } ?: NoteStyle.FUNNY,
    )

    override fun saveNews(news: RunNewsSettings) {
        settings.putBoolean(AFTER_RUN, news.afterRun)
        settings.putBoolean(WEEKLY, news.weekly)
        settings.putBoolean(SKIPPED, news.skipped)
        settings.putBoolean(RIVAL, news.rival)
        settings.putBoolean(STREETS, news.streets)
        settings.putBoolean(BIRTHDAYS, news.birthdays)
        settings.putBoolean(FOLLOWS, news.follows)
        settings.putString(STYLE, news.style.name)
    }

    override fun seenUpTo(): Instant? = settings.getLongOrNull(SEEN)?.let(Instant::fromEpochMilliseconds)

    override fun seen(upTo: Instant?) {
        if (upTo == null) settings.remove(SEEN) else settings.putLong(SEEN, upTo.toEpochMilliseconds())
    }

    override fun trophiesSeen(): Set<String> = settings.getString(TROPHIES, "").split(',').filter { it.isNotBlank() }.toSet()

    override fun seeTrophies(names: Set<String>) {
        if (names.isEmpty()) settings.remove(TROPHIES) else settings.putString(TROPHIES, names.sorted().joinToString(","))
    }

    override fun rankSeen(): Int = settings.getInt(RANK, 0)

    override fun seeRank(steps: Int) = settings.putInt(RANK, steps)

    override fun rivalSeen(): String? = settings.getStringOrNull(RIVAL_SEEN)

    override fun seeRival(standing: String?) {
        if (standing == null) settings.remove(RIVAL_SEEN) else settings.putString(RIVAL_SEEN, standing)
    }

    override fun streetsSeen(): String? = settings.getStringOrNull(STREETS_SEEN)

    override fun seeStreets(standing: String?) {
        if (standing == null) settings.remove(STREETS_SEEN) else settings.putString(STREETS_SEEN, standing)
    }

    override fun easyCardTurned(): LocalDate? = settings.getIntOrNull(EASY_CARD)?.let { LocalDate.fromEpochDays(it) }

    override fun turnEasyCard(day: LocalDate?) {
        if (day == null) settings.remove(EASY_CARD) else settings.putInt(EASY_CARD, day.toEpochDays().toInt())
    }

    override fun welcomeDue(): Boolean = settings.getBoolean(WELCOME, false)

    override fun setWelcomeDue(due: Boolean) = settings.putBoolean(WELCOME, due)

    override fun termsAgreed(): Int = settings.getInt(TERMS, 0)

    override fun setTermsAgreed(version: Int) = settings.putInt(TERMS, version)

    override fun yearSeen(): Int? = settings.getIntOrNull(YEAR)

    override fun seeYear(year: Int?) {
        if (year == null) settings.remove(YEAR) else settings.putInt(YEAR, year)
    }

    override fun seasonSeen(): LocalDate? = settings.getStringOrNull(SEASON)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    override fun seeSeason(start: LocalDate?) = keep(SEASON, start?.toString())

    override fun birthdaysTold(): Set<String> = settings.getString(BIRTHDAYS_TOLD, "").split('\n').filter { it.isNotBlank() }.toSet()

    override fun tellBirthdays(told: Set<String>) = keep(BIRTHDAYS_TOLD, told.sorted().joinToString("\n").ifEmpty { null })

    override fun followsAsked() = settings.getBoolean(FOLLOWS_ASKED, false)

    override fun askFollows(asked: Boolean) = settings.putBoolean(FOLLOWS_ASKED, asked)

    override fun followsTold(): Set<String> = settings.getString(FOLLOWS_TOLD, "").split(',').filter { it.isNotBlank() }.toSet()

    override fun tellFollows(told: Set<String>) = keep(FOLLOWS_TOLD, told.sorted().joinToString(",").ifEmpty { null })

    override fun weekSeen(): LocalDate? = settings.getStringOrNull(WEEK)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    override fun seeWeek(monday: LocalDate?) = keep(WEEK, monday?.toString())

    override fun arrivalsGreeted(): Instant? = instant(GREETED)

    override fun greetArrivals(upTo: Instant?) = keep(GREETED, upTo)

    override fun arrivalsInFeed(): Instant? = instant(IN_FEED)

    override fun seeArrivalsInFeed(upTo: Instant?) = keep(IN_FEED, upTo)

    private fun instant(name: String) = settings.getLongOrNull(name)?.let(Instant::fromEpochMilliseconds)

    private fun keep(name: String, at: Instant?) {
        if (at == null) settings.remove(name) else settings.putLong(name, at.toEpochMilliseconds())
    }

    override fun messageSeen(): String? = settings.getStringOrNull(MESSAGE)

    override fun seeMessage(id: String?) = keep(MESSAGE, id)

    override fun giftSeen(): String? = settings.getStringOrNull(GIFT)

    override fun seeGift(gift: String?) = keep(GIFT, gift)

    override fun trialEnds(): Instant? = settings.getLongOrNull(TRIAL)?.let(Instant::fromEpochMilliseconds)

    override fun setTrialEnds(at: Instant?) {
        if (at == null) settings.remove(TRIAL) else settings.putLong(TRIAL, at.toEpochMilliseconds())
    }

    private fun keep(name: String, value: String?) {
        if (value == null) settings.remove(name) else settings.putString(name, value)
    }

    private companion object {
        const val GREETED = "arrivals_greeted"
        const val IN_FEED = "arrivals_in_feed"
        const val MESSAGE = "message_seen"
        const val SEASON = "season_seen"
        const val WEEK = "week_seen"
        /** Under a new name since it is on by itself: before, off was only what nobody had looked at. */
        const val FOLLOWS = "news_follows_on"
        const val FOLLOWS_ASKED = "news_follows_asked"
        const val FOLLOWS_TOLD = "follows_told"
        const val BIRTHDAYS = "notify_birthdays"
        const val BIRTHDAYS_TOLD = "birthdays_told"
        const val GIFT = "plus_gift_seen"
        const val TRIAL = "plus_trial_ends"
        const val ON = "morning_reminder_on"
        const val MINUTE = "morning_reminder_minute"
        const val AFTER_RUN = "notify_after_run"
        const val WEEKLY = "notify_weekly"
        const val SKIPPED = "notify_skipped"
        const val RIVAL = "notify_rival"
        const val RIVAL_SEEN = "rival_seen"
        const val STREETS = "notify_streets"
        const val STREETS_SEEN = "streets_seen"
        const val STYLE = "notify_style"
        const val SEEN = "notify_seen_up_to"
        const val YEAR = "year_seen"
        const val TERMS = "terms.agreed"
        const val WELCOME = "welcome_due"
        const val EASY_CARD = "easy_card_turned"
        const val RANK = "rank_seen"
        const val TROPHIES = "trophies_seen"
    }
}
