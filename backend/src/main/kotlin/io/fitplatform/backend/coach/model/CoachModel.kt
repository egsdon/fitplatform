package io.fitplatform.backend.coach.model

import kotlinx.serialization.json.JsonObject

/**
 * A language model the coach writes with: one adapter per provider. None is set up until a provider and its key are
 * chosen; without one the coach's endpoints answer `COACH_NOT_CONNECTED` and nothing pretends to be the coach.
 * The model never sees a key, and nothing it is sent identifies you beyond your training data.
 */
interface CoachModel {
    /** Provider and model, e.g. `openai/<model>`: logged with each call and shown on each proposal. */
    val name: String

    /** One completion. Throws [CoachModelException] when the provider fails or times out. */
    fun complete(request: ModelRequest): ModelReply
}

/**
 * [system]: the versioned instructions. [messages]: the data, then (on a retry) the rejected answer and what was
 * wrong with it. [schema]: the JSON Schema the answer must follow, for providers that enforce one.
 */
data class ModelRequest(val system: String, val messages: List<ModelMessage>, val schema: JsonObject, val maxOutputTokens: Int)

data class ModelMessage(val role: Role, val text: String) {
    enum class Role { USER, ASSISTANT }
}

/** The answer's text, and what it used and cost when the provider says. */
data class ModelReply(val text: String, val inputTokens: Int? = null, val outputTokens: Int? = null, val costMicros: Long? = null)

class CoachModelException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
