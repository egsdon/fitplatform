package io.fitplatform.backend.activity

import io.fitplatform.backend.shoe.ShoeRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.RecordsDto
import io.fitplatform.contracts.api.activity.SourcedValue
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import java.time.Clock
import java.util.Base64
import java.util.UUID
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

@Service
class ActivityService(
    private val activities: ActivityRepository,
    private val blobs: BlobStore,
    private val clock: Clock,
    private val events: ApplicationEventPublisher,
    private val shoes: ShoeRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun page(userId: UUID, sport: Sport?, from: String?, to: String?, cursor: String?, limit: Int?): ActivityPageDto {
        val errors = mutableListOf<FieldError>()
        val fromInstant = parseInstant("from", from, errors)
        val toInstant = parseInstant("to", to, errors)
        val after = cursor?.let(::decodeCursor)
        if (cursor != null && after == null) errors += FieldError("cursor", "INVALID", "Invalid cursor.")
        val size = limit ?: DEFAULT_PAGE
        if (size !in 1..MAX_PAGE) errors += FieldError("limit", "OUT_OF_RANGE", "Use 1 to $MAX_PAGE.")
        if (errors.isNotEmpty()) throw ApiException.validation(errors)

        // One extra row tells whether another page follows.
        val rows = activities.page(userId, sport, fromInstant, toInstant, after, size + 1)
        val items = rows.take(size)
        val next = if (rows.size > size) items.last().let { encodeCursor(it.startAt, UUID.fromString(it.id)) } else null
        return ActivityPageDto(items, next)
    }

    fun detail(userId: UUID, id: UUID): ActivityDetailDto {
        val row = activities.findDetail(userId, id) ?: throw notFound()
        return ActivityDetailDto(
            summary = row.summary,
            timerS = row.timerS,
            maxSpeedMps = row.maxSpeedMps,
            maxHr = row.maxHr,
            avgCadence = row.avgCadence,
            maxCadence = row.maxCadence,
            cadenceUnit = if (row.avgCadence != null || row.maxCadence != null) ActivityRepository.cadenceUnitFor(row.summary.sport) else null,
            avgPower = row.avgPower,
            maxPower = row.maxPower,
            totalDescentM = row.totalDescentM,
            calories = row.calories,
            deviceTrainingLoad = row.deviceTrainingLoad?.let {
                SourcedValue(it, MetricSource.DEVICE)
            },
            startLat = row.startLat,
            startLng = row.startLng,
            device = row.device,
            laps = activities.laps(id),
            splitsKm = row.splitsKm,
            splitsMile = row.splitsMile,
            bestEfforts = activities.bestEfforts(id),
            availableStreams = activities.streamMetrics(id),
            shoe = shoes.ofActivity(id),
            trainingEffect = row.trainingEffect,
        )
    }

    fun streams(userId: UUID, id: UUID, metrics: String?, maxPoints: Int?): ActivityStreamsDto {
        val row = activities.findDetail(userId, id) ?: throw notFound()
        val requested = parseMetrics(metrics)
        val points = maxPoints ?: DEFAULT_POINTS
        if (points !in MIN_POINTS..MAX_POINTS) {
            throw ApiException.validation(listOf(FieldError("maxPoints", "OUT_OF_RANGE", "Use $MIN_POINTS to $MAX_POINTS.")))
        }
        val stored = activities.streams(id, requested + StreamMetric.TIME_OFFSET).associate { it.metric to it.values }
        val time = stored[StreamMetric.TIME_OFFSET]
            ?: return ActivityStreamsDto(id.toString(), 0, null, emptyMap())
        val ordered = stored.toSortedMap(compareBy { it.ordinal })
        return ActivityStreamsDto(
            activityId = id.toString(),
            originalSampleCount = time.size,
            cadenceUnit = if (StreamMetric.CADENCE in ordered) ActivityRepository.cadenceUnitFor(row.summary.sport) else null,
            streams = ActivityMetrics.downsample(ordered, points),
        )
    }

    fun delete(userId: UUID, id: UUID) {
        val key = activities.softDelete(userId, id, clock.instant().toKotlinInstant()) ?: throw notFound()
        events.publishEvent(ActivityDeleted(userId, id))
        if (key.isNotEmpty()) {
            try {
                blobs.delete(key)
            } catch (e: Exception) {
                // The activity is gone for the user; an orphaned file is cleaned up later, not an error for them.
                log.warn("Could not delete stored file {}", key, e)
            }
        }
    }

    fun records(userId: UUID) = RecordsDto(activities.personalRecords(userId), activities.longestRun(userId))

    private fun parseMetrics(metrics: String?): Set<StreamMetric> {
        if (metrics.isNullOrBlank()) return StreamMetric.entries.toSet()
        val names = metrics.split(',').map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        val unknown = names.filter { n -> StreamMetric.entries.none { it.name == n } }
        if (unknown.isNotEmpty()) {
            throw ApiException.validation(listOf(FieldError("metrics", "UNKNOWN", "Unknown metrics: ${unknown.joinToString()}.")))
        }
        return names.map(StreamMetric::valueOf).toSet()
    }

    private fun parseInstant(field: String, value: String?, errors: MutableList<FieldError>): Instant? {
        if (value.isNullOrBlank()) return null
        return try {
            Instant.parse(value)
        } catch (_: IllegalArgumentException) {
            errors += FieldError(field, "INVALID", "Use an ISO-8601 instant, e.g. 2026-12-01T00:00:00Z.")
            null
        }
    }

    private fun encodeCursor(startAt: Instant, id: UUID): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString("$startAt|$id".toByteArray())

    private fun decodeCursor(cursor: String): PageCursor? = try {
        val (start, id) = String(Base64.getUrlDecoder().decode(cursor)).split('|', limit = 2)
        PageCursor(Instant.parse(start), UUID.fromString(id))
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IndexOutOfBoundsException) {
        null
    }

    private fun notFound() = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Activity not found")

    /** Public so the OpenAPI document can state the limits. */
    companion object {
        const val DEFAULT_PAGE = 30
        const val MAX_PAGE = 100
        const val DEFAULT_POINTS = 1000
        const val MIN_POINTS = 10
        const val MAX_POINTS = 5000
    }
}
