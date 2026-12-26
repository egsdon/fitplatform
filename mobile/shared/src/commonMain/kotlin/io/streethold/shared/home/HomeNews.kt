package io.streethold.shared.home

import io.streethold.contracts.api.news.MessageDto
import io.streethold.contracts.api.news.NewsDto
import io.streethold.domain.NewsRepository
import io.streethold.domain.Outcome
import io.streethold.domain.ReminderSettings
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The message for everyone, on Home until it is closed here or taken down, and how many notifications are not seen yet. */
class HomeNews(private val repo: NewsRepository, private val settings: ReminderSettings) {
    private val _message = MutableStateFlow<MessageDto?>(null)
    val message: StateFlow<MessageDto?> = _message.asStateFlow()
    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    /** While the app is in front. */
    suspend fun follow() {
        while (true) {
            look()
            delay(NewsDto.EVERY_S.seconds)
        }
    }

    suspend fun look() {
        val news = (repo.get() as? Outcome.Success)?.value ?: return
        _message.value = news.message?.takeIf { it.id != settings.messageSeen() }
        _unread.value = news.unread
    }

    /** The list was looked at. */
    fun noticesSeen() {
        _unread.value = 0
    }

    fun forget() {
        _message.value = null
        _unread.value = 0
    }

    fun close() {
        _message.value?.let { settings.seeMessage(it.id) }
        _message.value = null
    }
}
