package io.fitplatform.contracts.api

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * `POST /crashes`: the app stopped by itself. [error] is the kind of error and [stack] where in the code it was, never
 * the error's own words, as they may hold something personal.
 */
@Serializable
data class CrashReportRequest(
    /** `ANDROID` or `IOS`. */
    val platform: String,
    val appVersion: String,
    val system: String,
    val device: String,
    @Serializable(with = IsoInstantSerializer::class) val at: Instant,
    val error: String,
    val stack: String,
) {
    companion object {
        const val MAX_WORDS = 200
        const val MAX_STACK = 8_000
    }
}
