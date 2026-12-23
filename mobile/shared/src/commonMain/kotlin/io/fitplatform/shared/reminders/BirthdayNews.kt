package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.load
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.birthday_friend
import io.fitplatform.shared.resources.birthday_friend_text
import io.fitplatform.shared.resources.birthday_wished_you
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** A note when a friend has a birthday, and when one wished you a happy one: once each, never at night. */
class BirthdayNews(
    private val friends: FriendsRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    /** What there is to tell now, by a name of its own: gone once the day is over, so next year it is new. */
    private fun all(f: FriendsDto): Map<String, Pair<UiText, UiText?>> = buildMap {
        f.runners.filter { it.birthday && !it.you }.forEach { put("day ${it.id}", uiText(Res.string.birthday_friend, it.name) to uiText(Res.string.birthday_friend_text)) }
        f.wishes.forEach { put("wish $it", uiText(Res.string.birthday_wished_you, it) to null) }
    }

    fun seenInApp(f: FriendsDto) {
        val now = all(f).keys
        if (now != settings.birthdaysTold()) settings.tellBirthdays(now)
    }

    fun forget() = settings.tellBirthdays(emptySet())

    suspend fun tell() {
        if (!settings.readNews().birthdays || clock.now().toLocalDateTime(zone()).hour !in RivalNews.AWAKE) return
        val now = all((friends.get() as? Outcome.Success ?: return).value)
        val before = settings.birthdaysTold()
        settings.tellBirthdays(now.keys)
        now.filterKeys { it !in before }.forEach { (key, note) ->
            notifier.show(Nudge(ID + (key.hashCode() and 0xff), clock.now(), words(note.first), note.second?.let { words(it) }.orEmpty(), AppPage(AppPage.Kind.FRIENDS)))
        }
    }

    private companion object {
        const val ID = 7_500
    }
}
