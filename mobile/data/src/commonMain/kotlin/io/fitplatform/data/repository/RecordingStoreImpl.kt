package io.fitplatform.data.repository

import com.russhwolf.settings.Settings
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.OpenRecording
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.Strap
import io.fitplatform.domain.WaitingRecording
import kotlin.time.Instant

class RecordingStoreImpl(private val db: FitDatabase, private val session: SessionManager) : RecordingStore {
    private val q get() = db.recordingQueries

    override fun begin(id: String, sport: Sport, startAt: Instant, indoor: Boolean) {
        q.begin(id, session.currentUserId ?: return, sport.name, startAt.toEpochMilliseconds(), if (indoor) 1 else 0)
    }

    override fun add(id: String, point: TrackPoint, timerMs: Long) = db.transaction {
        q.addPoint(id, point.elapsedMs, point.lat, point.lng, point.distanceM, point.hr?.toLong())
        q.setTimer(timerMs, id)
    }

    override fun guide(id: String, guide: String) {
        q.setGuide(guide, id)
    }

    override fun open(): OpenRecording? {
        val row = q.selectOpen(session.currentUserId ?: return null).executeAsOneOrNull() ?: return null
        val sport = Sport.entries.firstOrNull { it.name == row.sport } ?: Sport.OTHER
        val points = q.points(row.id).executeAsList().map { TrackPoint(it.elapsed_ms, it.lat, it.lng, it.distance_m, it.hr?.toInt()) }
        return OpenRecording(row.id, sport, Instant.fromEpochMilliseconds(row.started_at), row.timer_ms, points, row.guide, row.indoor != 0L)
    }

    override fun finish(id: String, file: ByteArray) = db.transaction {
        q.setFile(file, id)
        q.deletePoints(id)
    }

    override fun waiting(): List<WaitingRecording> {
        val user = session.currentUserId ?: return emptyList()
        return q.selectWaiting(user).executeAsList().mapNotNull { row -> row.file_?.let { WaitingRecording(row.id, it) } }
    }

    override fun remove(id: String) = db.transaction {
        q.deletePoints(id)
        q.delete(id)
    }
}

class RecordSettingsImpl(private val settings: Settings) : RecordSettings {
    override var cue: RunCue
        get() = settings.getStringOrNull(CUE).let { saved -> RunCue.entries.firstOrNull { it.name == saved } } ?: RunCue.HYPE
        set(value) = settings.putString(CUE, value.name)

    override var strap: Strap?
        get() = settings.getStringOrNull(STRAP)?.let { Strap(it, settings.getString(STRAP_NAME, "")) }
        set(value) {
            if (value == null) settings.remove(STRAP) else settings.putString(STRAP, value.id)
            if (value == null) settings.remove(STRAP_NAME) else settings.putString(STRAP_NAME, value.name)
        }

    override var live: Boolean
        get() = settings.getBoolean(LIVE, false)
        set(value) = settings.putBoolean(LIVE, value)

    override var safety: String?
        get() = settings.getStringOrNull(SAFETY)
        set(value) = if (value == null) settings.remove(SAFETY) else settings.putString(SAFETY, value)

    override var safetyOwed: SafetyRunRequest?
        get() = settings.getStringOrNull(SAFETY_OWED)?.let { runCatching { ContractsJson.decodeFromString(SafetyRunRequest.serializer(), it) }.getOrNull() }
        set(value) = if (value == null) settings.remove(SAFETY_OWED) else settings.putString(SAFETY_OWED, ContractsJson.encodeToString(SafetyRunRequest.serializer(), value))

    override var autoPause: Boolean
        get() = settings.getBoolean(AUTO_PAUSE, true)
        set(value) = settings.putBoolean(AUTO_PAUSE, value)

    private companion object {
        const val LIVE = "record_live"
        const val SAFETY = "safety_link"
        const val SAFETY_OWED = "safety_owed"
        const val AUTO_PAUSE = "record_auto_pause"
        const val CUE = "record_cue"
        const val STRAP = "record_strap"
        const val STRAP_NAME = "record_strap_name"
    }
}
