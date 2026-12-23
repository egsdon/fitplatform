package io.fitplatform.backend.activity

import io.fitplatform.backend.activity.fit.ParsedActivity
import io.fitplatform.backend.activity.fit.Samples
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.rank.PointRun
import java.time.Clock
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service

/** Activities typed in. They are in the log and the plan, and count for no points or games: see [ActivitySource.MANUAL]. */
@Service
class ManualActivities(private val activities: ActivityRepository, private val profiles: ProfileRepository, private val events: ApplicationEventPublisher, private val clock: Clock) {
    fun add(userId: UUID, req: NewActivityRequest): ActivitySummaryDto {
        val now = clock.instant().toKotlinInstant()
        val name = req.name?.trim()?.ifEmpty { null }
        val note = req.note?.trim()?.ifEmpty { null }
        val meters = req.distanceM
        val speed = if (meters != null && req.durationS > 0) meters / req.durationS else null
        val errors = buildList {
            // The phone's clock may be a little ahead.
            if (req.startAt > now + 5.minutes || req.startAt < EARLIEST) add(FieldError("startAt", "INVALID", "Pick a day that has been."))
            if (req.utcOffsetS != null && req.utcOffsetS!! !in -MOST_OFFSET_S..MOST_OFFSET_S) add(FieldError("utcOffsetS", "INVALID", "Not a time zone."))
            if (req.durationS !in 60..MOST_S) add(FieldError("durationS", "INVALID", "Pick how long it took."))
            if (meters != null && meters !in 1.0..MOST_M) add(FieldError("distanceM", "INVALID", "Pick how far it was."))
            else if (speed != null && speed > (if (req.sport in ON_FOOT) PointRun.FASTEST_MPS else MOST_MPS)) add(FieldError("distanceM", "TOO_FAST", "That is faster than anyone can go. Check the time and the distance."))
            if ((name?.length ?: 0) > ActivityChangeRequest.MAX_NAME) add(FieldError("name", "INVALID", "Use at most ${ActivityChangeRequest.MAX_NAME} characters."))
            if ((note?.length ?: 0) > ActivityChangeRequest.MAX_NOTE) add(FieldError("note", "TOO_LONG", "Use at most ${ActivityChangeRequest.MAX_NOTE} characters."))
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        val seconds = req.durationS.toDouble()
        if (activities.findOverlapping(userId, req.sport, req.startAt, seconds).isNotEmpty()) {
            throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "You already have an activity from that time")
        }
        val zone = profiles.find(userId)?.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        val id = Uuid7.next()
        activities.insert(
            NewActivity(
                id = id, userId = userId, source = ActivitySource.MANUAL, fitFileKey = null, fitSha256 = null, originalFileName = null,
                parsed = ParsedActivity(
                    sport = req.sport, subSport = null, fitSport = null, startAt = req.startAt, utcOffsetS = req.utcOffsetS, elapsedS = seconds, timerS = seconds, distanceM = meters,
                    avgSpeedMps = speed, maxSpeedMps = null, avgHr = null, maxHr = null, avgCadence = null, maxCadence = null, cadenceUnit = null, avgPower = null, maxPower = null,
                    totalAscentM = null, totalDescentM = null, calories = null, deviceTrainingLoad = null, device = null, laps = emptyList(), samples = Samples(DoubleArray(0), emptyMap()),
                ),
                name = name ?: ActivityImportService.defaultName(req.sport, null, req.startAt, req.utcOffsetS, zone),
                movingS = seconds, trainingLoad = null, trainingLoadMaxHr = null, startLat = null, startLng = null, polyline = null,
                splitsKm = emptyList(), splitsMile = emptyList(), bestEfforts = emptyList(), now = now,
            ),
        )
        if (note != null) activities.saveStory(userId, id, name ?: activities.findTimed(userId, id)!!.summary.name, note, null, now)
        events.publishEvent(ActivityImported(userId, id))
        return activities.findTimed(userId, id)!!.summary
    }

    private companion object {
        val EARLIEST = Instant.parse("1970-01-01T00:00:00Z")
        val ON_FOOT = setOf(Sport.RUNNING, Sport.WALKING, Sport.HIKING)
        const val MOST_OFFSET_S = 18 * 3600
        const val MOST_S = 48 * 3600
        const val MOST_M = 1_000_000.0
        const val MOST_MPS = 30.0
    }
}
