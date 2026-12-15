package io.fitplatform.backend.coach

import io.fitplatform.backend.coach.model.CoachModel
import io.fitplatform.backend.coach.model.CoachModelException
import io.fitplatform.backend.coach.model.ModelReply
import io.fitplatform.backend.coach.model.ModelRequest
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.coach.CoachAnswer
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The coach's model in tests: answers what a test scripted, in order, and keeps what it was asked. With nothing
 * scripted it fails like a provider that is down. Tests only: the app itself has no model until one is set up.
 */
@Component
class ScriptedCoachModel : CoachModel {
    override val name = "test/scripted"

    private val replies = ConcurrentLinkedQueue<String>()

    /** Answered when nothing is scripted; null fails instead. The UI test server sets one. */
    @Volatile var fallback: String? = null
    val requests = ConcurrentLinkedQueue<ModelRequest>()

    fun reset() {
        fallback = null
        replies.clear()
        requests.clear()
    }

    fun reply(vararg texts: String) = apply { replies.addAll(texts) }

    fun answer(vararg answers: CoachAnswer) = reply(*answers.map { ContractsJson.encodeToString(CoachAnswer.serializer(), it) }.toTypedArray())

    override fun complete(request: ModelRequest): ModelReply {
        requests += request
        val text = replies.poll() ?: fallback ?: throw CoachModelException("Nothing scripted")
        return ModelReply(text, inputTokens = request.messages.sumOf { it.text.length } / 4, outputTokens = text.length / 4, costMicros = 10)
    }
}
