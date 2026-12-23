package io.fitplatform.contracts.api.news

import kotlinx.serialization.Serializable

/** `GET /news`: asked every [EVERY_S] seconds while the app is in front, which is also how the server knows who is online. */
@Serializable
data class NewsDto(val message: MessageDto? = null) {
    companion object {
        const val EVERY_S = 120
    }
}

/** What the people behind the app tell everyone. A new one has a new [id]. */
@Serializable
data class MessageDto(val id: String, val text: String)
