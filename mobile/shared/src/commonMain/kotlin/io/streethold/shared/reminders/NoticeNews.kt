package io.streethold.shared.reminders

import io.streethold.contracts.api.friends.NoticeDto
import io.streethold.contracts.api.friends.NoticeKind
import io.streethold.domain.NewsRepository
import io.streethold.domain.Outcome
import io.streethold.domain.ReminderSettings
import io.streethold.domain.ServerClock
import io.streethold.shared.AppPage
import io.streethold.shared.UiText
import io.streethold.shared.load
import io.streethold.shared.resources.Res
import io.streethold.shared.resources.follow_asks
import io.streethold.shared.resources.follow_new
import io.streethold.shared.resources.notice_accepted
import io.streethold.shared.resources.notice_comment
import io.streethold.shared.resources.notice_like
import io.streethold.shared.resources.notice_more
import io.streethold.shared.resources.notice_reply
import io.streethold.shared.uiText
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** What someone did, in one sentence. */
internal fun NoticeDto.words(): UiText = uiText(
    when (kind) {
        NoticeKind.LIKE -> Res.string.notice_like
        NoticeKind.COMMENT -> Res.string.notice_comment
        NoticeKind.REPLY -> Res.string.notice_reply
        NoticeKind.FOLLOW -> Res.string.follow_new
        NoticeKind.ASK -> Res.string.follow_asks
        NoticeKind.ACCEPTED -> Res.string.notice_accepted
    },
    person.name,
)

/** A note on the phone when someone follows you, likes your run or writes: once for each, never at night, and not for what was seen in the app. */
class NoticeNews(
    private val repo: NewsRepository,
    private val settings: ReminderSettings,
    private val notifier: Notifier,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val words: suspend (UiText) -> String = { it.load() },
) {
    fun forget() = settings.tellNotices(null)

    suspend fun tell() {
        if (!settings.readNews().follows || clock.now().toLocalDateTime(zone()).hour !in AWAKE) return
        val told = settings.noticesTold()
        val new = (repo.notices() as? Outcome.Success ?: return).value.notices.filter { it.new && (told == null || it.at > told) }
        val first = new.firstOrNull() ?: return
        settings.tellNotices(first.at)
        val title = words(first.words()).let { if (new.size == 1) it else words(uiText(Res.string.notice_more, it, new.size - 1)) }
        notifier.show(Nudge(ID, clock.now(), title, first.text.orEmpty(), AppPage(AppPage.Kind.NOTICES)))
    }

    private companion object {
        /** The hours of the day in which something may be told. */
        val AWAKE = 7..21
        const val ID = 7_414
    }
}
