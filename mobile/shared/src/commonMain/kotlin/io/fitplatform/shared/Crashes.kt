package io.fitplatform.shared

import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.domain.AppError
import io.fitplatform.domain.CrashRepository
import io.fitplatform.domain.CrashSettings
import io.fitplatform.domain.Outcome
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** Where the phone keeps what stopped the app, until it is open again. */
interface CrashFile {
    fun read(): String?
    fun write(text: String)
    fun delete()
}

/** Sends what stopped the app the last time, if it may. */
class CrashReports(private val file: CrashFile?, private val settings: CrashSettings, private val server: CrashRepository, private val disk: CoroutineDispatcher = Dispatchers.IO) {
    suspend fun send() {
        val file = file ?: return
        val report = withContext(disk) { file.read()?.let(::decode) }
        val waits = report != null && settings.send && when ((server.send(report) as? Outcome.Failure)?.error) {
            AppError.Network, AppError.SessionExpired -> true
            else -> false
        }
        if (!waits) withContext(disk) { file.delete() }
    }

    private fun decode(json: String): CrashReportRequest? = try {
        ContractsJson.decodeFromString(CrashReportRequest.serializer(), json)
    } catch (_: SerializationException) {
        null
    }

    companion object {
        /** What is kept of [error]: its kinds and the places in the code. Its own words may hold something personal. */
        fun words(error: Throwable, platform: String, version: String, system: String, device: String, places: (Throwable) -> List<String>): String {
            val chain = generateSequence(error) { it.cause }.take(MAX_CAUSES).toList()
            val stack = chain.joinToString("\n") { t -> (listOf(kind(t)) + places(t)).joinToString("\n  ") }
            return ContractsJson.encodeToString(
                CrashReportRequest.serializer(),
                CrashReportRequest(platform, version, system, device, Clock.System.now(), kind(chain.last()), stack.take(CrashReportRequest.MAX_STACK)),
            )
        }

        private fun kind(t: Throwable) = t::class.simpleName ?: "Throwable"
        private const val MAX_CAUSES = 5
    }
}
