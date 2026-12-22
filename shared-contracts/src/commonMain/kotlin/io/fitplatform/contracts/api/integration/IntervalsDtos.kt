package io.fitplatform.contracts.api.integration

import io.fitplatform.contracts.api.IsoInstantSerializer
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * The connection to intervals.icu, the free way to put planned workouts on a Garmin watch without a cable: the server
 * sends the coming workouts the person chose to their intervals.icu calendar, and intervals.icu sends the next 7 days on to
 * Garmin Connect (when "Upload planned workouts" is ticked there). The key is kept on the server, encrypted, and is
 * never sent back.
 */
@Serializable
data class IntervalsDto(
    /** Whether this server can keep a key: it needs its token encryption key. */
    val available: Boolean,
    val connected: Boolean,
    /** intervals.icu no longer accepts the saved key: connect again with a new one. */
    val keyRefused: Boolean = false,
    /** Whether "Upload planned workouts" is ticked there, without which nothing reaches Garmin; null until intervals.icu says. */
    val garminUpload: Boolean? = null,
    /** The name of the intervals.icu account. */
    val athleteName: String? = null,
    @Serializable(with = IsoInstantSerializer::class)
    val connectedAt: Instant? = null,
    /** When a workout was last sent or taken off. */
    @Serializable(with = IsoInstantSerializer::class)
    val lastSentAt: Instant? = null,
    /** Coming workouts on the intervals.icu calendar now. */
    val upcoming: Int = 0,
    /** The plans chosen to be sent: every workout of theirs goes, new and changed ones too. */
    val plans: List<String> = emptyList(),
    /** Workouts chosen one by one. */
    val workouts: List<String> = emptyList(),
    /** Chosen coming workouts a watch file can't hold (several sports in one, a swim with targets): these aren't sent. */
    val notSendable: Int = 0,
    /** Why sending failed, while it keeps failing. It is tried again by itself. */
    val lastError: String? = null,
)

/** The personal API key from intervals.icu → Settings → Developer Settings. */
@Serializable
data class ConnectIntervalsRequest(val apiKey: String)
