package io.fitplatform.shared.home

import io.fitplatform.contracts.api.news.MessageDto
import io.fitplatform.contracts.api.news.NewsDto
import io.fitplatform.domain.NewsRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ReminderSettings
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The message for everyone, on Home until it is closed here or taken down. */
class HomeNews(private val repo: NewsRepository, private val settings: ReminderSettings) {
    private val _message = MutableStateFlow<MessageDto?>(null)
    val message: StateFlow<MessageDto?> = _message.asStateFlow()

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
    }

    fun close() {
        _message.value?.let { settings.seeMessage(it.id) }
        _message.value = null
    }
}
