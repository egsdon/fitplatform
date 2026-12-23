package io.fitplatform.data.repository

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.fit.TrackPoint
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.domain.OpenRecording
import io.fitplatform.domain.RecordingStore
import io.fitplatform.domain.WaitingRecording
import kotlin.time.Instant

class RecordingStoreImpl(private val db: FitDatabase, private val session: SessionManager) : RecordingStore {
    private val q get() = db.recordingQueries

    override fun begin(id: String, sport: Sport, startAt: Instant) {
        q.begin(id, session.currentUserId ?: return, sport.name, startAt.toEpochMilliseconds())
    }

    override fun add(id: String, point: TrackPoint, timerMs: Long) = db.transaction {
        q.addPoint(id, point.elapsedMs, point.lat, point.lng, point.distanceM)
        q.setTimer(timerMs, id)
    }

    override fun open(): OpenRecording? {
        val row = q.selectOpen(session.currentUserId ?: return null).executeAsOneOrNull() ?: return null
        val sport = Sport.entries.firstOrNull { it.name == row.sport } ?: Sport.OTHER
        val points = q.points(row.id).executeAsList().map { TrackPoint(it.elapsed_ms, it.lat, it.lng, it.distance_m) }
        return OpenRecording(row.id, sport, Instant.fromEpochMilliseconds(row.started_at), row.timer_ms, points)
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
