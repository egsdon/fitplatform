package io.streethold.shared.reminders

import io.streethold.contracts.api.friends.PeopleDto
import io.streethold.contracts.api.friends.PersonRowDto
import io.streethold.domain.Outcome
import io.streethold.domain.PeopleRepository
import io.streethold.domain.ReminderSettings
import io.streethold.domain.ServerClock
import io.streethold.shared.AppPage
import io.streethold.shared.UiText
import io.streethold.shared.load
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.follow_asks
import io.streethold.shared.resources.follow_asks_many
import io.streethold.shared.resources.follow_new
import io.streethold.shared.resources.follow_new_many
import io.streethold.shared.uiText
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource

/** A note when someone follows you by themselves, or asks to: once for each, never at night. */
class FollowNews(
    private val people: PeopleRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    /** Those shown in the app need no note. */
    fun seenInApp(now: PeopleDto) = settings.tellFollows((now.people.map { it.id } + now.newFollowers.map { FOLLOWS + it.id }).toSet())

    fun forget() = settings.tellFollows(emptySet())

    suspend fun tell() {
        if (!settings.readNews().follows || clock.now().toLocalDateTime(zone()).hour !in AWAKE) return
        val now = (people.requests() as? Outcome.Success ?: return).value
        val before = settings.followsTold()
        seenInApp(now)
        show(ASKS, now.people.filter { it.id !in before }, Res.string.follow_asks, Res.string.follow_asks_many)
        show(NEW, now.newFollowers.filter { FOLLOWS + it.id !in before }, Res.string.follow_new, Res.string.follow_new_many)
    }

    private suspend fun show(id: Int, new: List<PersonRowDto>, one: StringResource, more: StringResource) {
        val first = new.firstOrNull() ?: return
        val title = if (new.size == 1) uiText(one, first.name) else uiText(more, first.name, new.size - 1)
        notifier.show(Nudge(id, clock.now(), words(title), "", AppPage(AppPage.Kind.PEOPLE)))
    }

    private companion object {
        /** The hours of the day in which something may be told. */
        val AWAKE = 7..21
        const val ASKS = 7_414
        const val NEW = 7_415

        /** Before the id of someone who follows, beside those who ask. */
        const val FOLLOWS = "+"
    }
}
