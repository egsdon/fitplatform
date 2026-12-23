package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.friends.RivalDto
import io.fitplatform.domain.FriendsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.load
import io.fitplatform.shared.progress.RecoveryFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.notify_rival_first
import io.fitplatform.shared.resources.notify_rival_passed
import io.fitplatform.shared.resources.notify_rival_score
import io.fitplatform.shared.uiText
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * A note when your rival gets ahead of you this week, found by the check in the background ([BackgroundCheck]). Once
 * each time it happens, never at night, and not when the app has already shown it.
 */
class RivalNews(
    private val friends: FriendsRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    /** The app showed how it stands. */
    fun seenInApp(rival: RivalDto?) = settings.seeRival(rival?.let(::standing))

    /** Signed out: the next account starts afresh. */
    fun forget() = settings.seeRival(null)

    suspend fun tell() {
        // At night nothing is asked and nothing kept, so the morning's first check still tells.
        if (!settings.readNews().rival || clock.now().toLocalDateTime(zone()).hour !in AWAKE) return
        val rival = (friends.get() as? Outcome.Success ?: return).value.rival
        val before = settings.rivalSeen()
        seenInApp(rival)
        // Only a change within one week against one rival is being passed; a first look is not.
        if (rival == null || rival.points <= rival.yourPoints || before != week(rival) + IN_FRONT) return
        val title = uiText(if (rival.yourPoints == 0) Res.string.notify_rival_first else Res.string.notify_rival_passed, rival.name)
        val score = uiText(Res.string.notify_rival_score, RecoveryFormat.grouped(rival.points), RecoveryFormat.grouped(rival.yourPoints))
        val seed = rival.points + rival.yourPoints
        notifier.show(Nudge(ID, clock.now(), words(title), listOfNotNull(score, Jokes.rival(settings.readNews().style, seed)).map { words(it) }.joinToString(" "), AppPage(AppPage.Kind.FRIENDS)))
    }

    private fun week(r: RivalDto) = "${r.id}|${TrainingFormat.monday(clock.now().toLocalDateTime(zone()).date)}|"

    private fun standing(r: RivalDto) = week(r) + if (r.points > r.yourPoints) BEHIND else IN_FRONT

    internal companion object {
        /** The hours of the day in which something may be told. */
        val AWAKE = 7..21
        private const val ID = 7_412

        /** Level counts as not behind. */
        private const val IN_FRONT = "front"
        private const val BEHIND = "behind"
    }
}
