package io.fitplatform.domain

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.contracts.fit.TrackPoint
import kotlin.time.Instant

/** A recording that wasn't finished: the app was closed, or the phone went off. */
data class OpenRecording(val id: String, val sport: Sport, val startAt: Instant, val timerMs: Long, val points: List<TrackPoint>, /** How far the workout it follows had come, as the recorder wrote it. */ val guide: String? = null, /** On a treadmill. */ val indoor: Boolean = false)

/** Finished, and not at the server yet. */
class WaitingRecording(val id: String, val file: ByteArray)

/**
 * What the phone recorded, kept on it point by point until the server has it. Belongs to who is signed in, and stays
 * when they sign out: it exists nowhere else. These block: call them away from the main thread.
 */
interface RecordingStore {
    fun begin(id: String, sport: Sport, startAt: Instant, indoor: Boolean = false)
    fun add(id: String, point: TrackPoint, timerMs: Long)
    fun guide(id: String, guide: String) = Unit
    fun open(): OpenRecording?
    fun finish(id: String, file: ByteArray)
    fun waiting(): List<WaitingRecording>

    /** Sent, or thrown away. */
    fun remove(id: String)
}

/** What a run being recorded says on its way. */
enum class RunCue { HYPE, VOICE, BUZZ, OFF }

/** A heart rate strap, as the phone knows it. */
data class Strap(val id: String, val name: String)

/** Choices of the recording page, kept on the phone. */
interface RecordSettings {
    var cue: RunCue
    var strap: Strap?

    /** Friends see how far a run is while it is recorded, and can cheer. */
    var live: Boolean

    /** The address of the page someone at home looks at; null without one. */
    var safety: String?
        get() = null
        set(_) {}

    /** That a run is over, still to be told there. */
    var safetyOwed: SafetyRunRequest?
        get() = null
        set(_) {}

    /** Standing still stops the time, moving on starts it again. */
    var autoPause: Boolean
}
