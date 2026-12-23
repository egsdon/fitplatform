package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.friends.PersonRowDto
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PeopleRepository
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.load
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.follow_asks
import io.fitplatform.shared.resources.follow_asks_many
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** A note when someone asks to follow you: once for each, never at night. */
class FollowNews(
    private val people: PeopleRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    /** Those shown in the app need no note. */
    fun seenInApp(asking: List<PersonRowDto>) = settings.tellFollows(asking.map { it.id }.toSet())

    fun forget() = settings.tellFollows(emptySet())

    suspend fun tell() {
        if (!settings.readNews().follows || clock.now().toLocalDateTime(zone()).hour !in RivalNews.AWAKE) return
        val asking = (people.requests() as? Outcome.Success ?: return).value.people
        val before = settings.followsTold()
        seenInApp(asking)
        val new = asking.filter { it.id !in before }
        if (new.isEmpty()) return
        val title = if (new.size == 1) uiText(Res.string.follow_asks, new.single().name) else uiText(Res.string.follow_asks_many, new.first().name, new.size - 1)
        notifier.show(Nudge(ID, clock.now(), words(title), "", AppPage(AppPage.Kind.PEOPLE)))
    }

    private companion object {
        const val ID = 7_414
    }
}
