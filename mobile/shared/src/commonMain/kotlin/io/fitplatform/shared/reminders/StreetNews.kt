package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.streets.LooseStreetDto
import io.fitplatform.contracts.api.streets.StreetToTakeDto
import io.fitplatform.contracts.api.streets.TerritoryDto
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.StreetsRepository
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.load
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.notify_street_back
import io.fitplatform.shared.resources.notify_street_days
import io.fitplatform.shared.resources.notify_street_keep
import io.fitplatform.shared.resources.notify_street_taken
import io.fitplatform.shared.resources.notify_street_threat
import io.fitplatform.shared.resources.notify_street_tomorrow
import io.fitplatform.shared.resources.notify_street_tonight
import io.fitplatform.shared.resources.notify_streets_going
import io.fitplatform.shared.resources.notify_streets_taken
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * A note when someone in town takes a street that was yours, or one of yours is about to go, found by the check in the
 * background ([BackgroundCheck]): at most every few hours, as a town is a lot to ask for, never at night, and not for
 * one the app has already shown.
 */
class StreetNews(
    private val streets: StreetsRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    /** The app showed which are yours and which of them are about to go: when, then a name a line, the latter after [GOING]. */
    fun seenInApp(t: TerritoryDto?) =
        settings.seeStreets(if (t?.sharing != true) null else (listOf("${clock.now().epochSeconds}") + t.names + t.loose.map { GOING + it.name }).joinToString("\n"))

    /** Signed out: the next account starts afresh. */
    fun forget() = settings.seeStreets(null)

    suspend fun tell() {
        val now = clock.now()
        if (!settings.readNews().streets || now.toLocalDateTime(zone()).hour !in AWAKE) return
        val before = settings.streetsSeen()?.split("\n")
        val asked = before?.firstOrNull()?.toLongOrNull()
        if (asked != null && now.epochSeconds - asked in 0 until EVERY.inWholeSeconds) return
        val t = (streets.refresh() as? Outcome.Success ?: return).value.territory
        seenInApp(t)
        if (t?.sharing != true || before == null) return
        val (going, yours) = before.drop(1).partition { it.startsWith(GOING) }
        tellTaken(t.toTake.filter { it.name in yours }, now)
        tellGoing(t.loose.filter { GOING + it.name !in going }, now)
    }

    private suspend fun tellTaken(lost: List<StreetToTakeDto>, now: Instant) {
        val first = lost.firstOrNull() ?: return
        val title = if (lost.size == 1) uiText(Res.string.notify_street_taken, first.owner, first.name) else uiText(Res.string.notify_streets_taken, lost.size)
        val text = listOf(
            if (lost.size == 1) UiText.Counted(Res.plurals.notify_street_back, first.days) else UiText.Plain(lost.take(MOST).joinToString { it.name } + "."),
            Jokes.rival(settings.readNews().style, lost.size + first.name.length),
        )
        notifier.show(Nudge(ID, now, words(title), text.filterNotNull().map { words(it) }.joinToString(" "), AppPage(AppPage.Kind.STREETS)))
    }

    private suspend fun tellGoing(loose: List<LooseStreetDto>, now: Instant) {
        val first = loose.firstOrNull() ?: return
        val threat = first.threat
        val title = when {
            loose.size > 1 -> uiText(Res.string.notify_streets_going, loose.size)
            first.daysLeft <= 0 -> uiText(Res.string.notify_street_tonight, first.name)
            threat != null -> uiText(Res.string.notify_street_threat, threat, first.name)
            first.daysLeft == 1 -> uiText(Res.string.notify_street_tomorrow, first.name)
            else -> uiText(Res.string.notify_street_days, first.name, first.daysLeft)
        }
        val text = if (loose.size > 1) UiText.Plain(loose.take(MOST).joinToString { it.name } + ".") else uiText(Res.string.notify_street_keep)
        notifier.show(Nudge(GOING_ID, now, words(title), words(text), AppPage(AppPage.Kind.STREETS)))
    }

    private companion object {
        val AWAKE = 7..21
        val EVERY = 4.hours
        const val ID = 7_413
        const val GOING_ID = 7_414
        const val GOING = "!"
        const val MOST = 3
    }
}
