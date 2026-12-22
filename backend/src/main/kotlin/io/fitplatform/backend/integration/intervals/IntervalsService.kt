package io.fitplatform.backend.integration.intervals

import io.fitplatform.backend.training.HrZones
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.sha256
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.integration.TokenCipher
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.backend.training.fit.WorkoutFitFile
import io.fitplatform.backend.training.invalidState
import io.fitplatform.backend.training.notFound
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.workout.WorkoutDefinition
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Clock
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.CRC32
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/**
 * Puts planned workouts on a Garmin watch through intervals.icu: the coming workouts of a plan someone chose to send,
 * and those chosen one by one, go to the person's
 * intervals.icu calendar as a FIT workout file, and intervals.icu sends the next 7 days on to Garmin Connect, which
 * the watch syncs with (when "Upload planned workouts" is ticked in intervals.icu's settings).
 *
 * Changes go out within a minute: [runDue] looks for a higher change number on the person's workouts. Only what is new
 * or changed is sent; a workout deleted, skipped or taken out of the plan is taken off the calendar. Workouts done or
 * in the past are left there as they are.
 */
@Service
class IntervalsService(
    props: IntervalsProperties,
    security: SecurityProperties,
    private val repo: IntervalsRepository,
    private val plans: PlanRepository,
    private val support: TrainingSupport,
    private val garminHealth: GarminHealthRepository,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val client = IntervalsClient(props.baseUrl)
    private val cipher = security.tokenEncryptionKey.takeIf { it.isNotBlank() }?.let { TokenCipher(Base64.getDecoder().decode(it)) }
    private val locks = ConcurrentHashMap<UUID, ReentrantLock>()

    val available: Boolean get() = cipher != null

    fun status(userId: UUID): IntervalsDto {
        val c = repo.find(userId) ?: return IntervalsDto(available = available, connected = false)
        val chosen = repo.chosen(userId)
        return IntervalsDto(
            available = available,
            connected = !c.keyRefused,
            keyRefused = c.keyRefused,
            garminUpload = c.garminUpload,
            athleteName = c.athleteName,
            connectedAt = c.connectedAt,
            lastSentAt = c.lastSentAt,
            upcoming = repo.countSentFrom(userId, support.userTime(userId).today),
            plans = chosen.plans.map { it.toString() },
            workouts = chosen.workouts.map { it.toString() },
            notSendable = c.notSendable,
            lastError = c.lastError,
        )
    }

    /**
     * Checks the key with intervals.icu and keeps it encrypted. Nothing is sent until something is chosen; with a new
     * key for the same account, what was chosen before goes on.
     */
    fun connect(userId: UUID, apiKey: String): IntervalsDto {
        val c = cipher ?: throw ApiException(
            HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.INTERVALS_NOT_CONFIGURED,
            "intervals.icu isn't set up on this server",
            "This server can't keep a key yet: set TOKEN_ENCRYPTION_KEY on it.",
        )
        val key = apiKey.trim()
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH || key.any { it.isWhitespace() || it.code < 33 || it.code > 126 }) {
            throw ApiException.validation(listOf(FieldError("apiKey", "INVALID", "Paste the API key from intervals.icu's settings")))
        }
        val athlete = try {
            client.athlete(key)
        } catch (e: IntervalsException.KeyRefused) {
            throw ApiException(
                HttpStatus.BAD_REQUEST, ErrorCodes.INTERVALS_KEY_REFUSED, "intervals.icu didn't accept the key",
                "Copy the API key again from intervals.icu → Settings → Developer Settings.",
            )
        } catch (e: IntervalsException) {
            log.warn("intervals.icu couldn't check a key for {}: {}", userId, e.message)
            throw ApiException(
                HttpStatus.BAD_GATEWAY, ErrorCodes.INTERVALS_UNAVAILABLE, "intervals.icu couldn't be reached",
                "Try again in a minute.",
            )
        }
        withLock(userId) {
            repo.connect(userId, c.encrypt(key, purpose(userId)), athlete.id, athlete.name, now())
            sendLogged(userId)
        }
        return status(userId)
    }

    /**
     * Sends a plan's coming workouts, and from then on what changes in it; or takes them off. A failure while sending
     * keeps the choice: it is tried again by itself, and the status says why.
     */
    fun choosePlan(userId: UUID, planId: UUID, send: Boolean): IntervalsDto = choose(userId) {
        if (send) {
            if (plans.findPlan(userId, planId) == null) throw notFound("Plan")
            repo.choosePlan(userId, planId)
        } else {
            repo.dropPlan(userId, planId)
        }
    }

    /** The same for one workout. */
    fun chooseWorkout(userId: UUID, workoutId: UUID, send: Boolean): IntervalsDto = choose(userId) {
        if (send) {
            val workout = plans.findWorkout(userId, workoutId) ?: throw notFound("Workout")
            val problems = WorkoutFitFile.problems(workout.definition)
            if (problems.isNotEmpty()) throw ApiException.validation(problems.map { it.copy(field = "definition.${it.field}") })
            repo.chooseWorkout(userId, workoutId)
        } else {
            repo.dropWorkout(userId, workoutId)
        }
    }

    /** Asks intervals.icu now, for someone who just changed its settings: see [justTurnedOn]. */
    fun check(userId: UUID): IntervalsDto {
        if (repo.find(userId)?.keyRefused == false) withLock(userId) { sendLogged(userId) }
        return status(userId)
    }

    private fun choose(userId: UUID, change: () -> Unit): IntervalsDto {
        withLock(userId) {
            if (repo.find(userId)?.keyRefused != false) throw invalidState("Not connected", "Connect intervals.icu first.")
            change()
            sendLogged(userId)
        }
        return status(userId)
    }

    /** Takes the coming workouts off intervals.icu when it still takes the key, then forgets the key. */
    fun disconnect(userId: UUID) = withLock(userId) {
        val c = repo.find(userId) ?: return@withLock
        if (!c.keyRefused) {
            val today = support.userTime(userId).today
            val doomed = repo.sent(userId).filter { it.scheduledOn >= today }
            try {
                doomed.chunked(CHUNK).forEach { chunk -> client.delete(key(c), chunk.map(::doomed)) }
            } catch (e: IntervalsException) {
                log.warn("intervals.icu: coming workouts of {} couldn't be taken off on disconnect: {}", userId, e.message)
            }
        }
        repo.delete(userId)
    }

    /** For each connection: sends what changed, at most once a minute; and every hour looks at everything again. */
    fun runDue() {
        val now = now()
        for (c in repo.connected()) {
            if (c.nextAttemptAt != null && c.nextAttemptAt > now) continue
            val stale = c.checkedAt == null || c.checkedAt < now - RECHECK_EVERY
            if (!stale && repo.workoutSeq(c.userId) == c.syncedSeq) continue
            // Being connected or disconnected right now: the next run looks again.
            val lock = lockOf(c.userId)
            if (!lock.tryLock()) continue
            try {
                sendLogged(c.userId)
            } finally {
                lock.unlock()
            }
        }
    }

    /** Sends now. Failures are kept on the connection, with when to try again, never thrown. */
    private fun sendLogged(userId: UUID) {
        val now = now()
        val c = repo.find(userId) ?: return
        try {
            send(c)
        } catch (e: IntervalsException.KeyRefused) {
            log.warn("intervals.icu refused the key of {}", userId)
            repo.markKeyRefused(userId, KEY_REFUSED_TEXT, now)
        } catch (e: IntervalsException.RateLimited) {
            val wait = maxOf(e.retryAfterSeconds ?: 0, MIN_WAIT.inWholeSeconds).seconds
            repo.markFailed(userId, "intervals.icu asked to wait. Trying again in ${wait.inWholeMinutes.coerceAtLeast(1)} min.", now + wait, now)
        } catch (e: IntervalsException) {
            log.warn("intervals.icu: sending for {} failed: {}", userId, e.message)
            repo.markFailed(userId, "intervals.icu couldn't be reached. Trying again soon.", now + backoff(c.failures), now)
        } catch (e: RuntimeException) {
            log.error("intervals.icu: sending for {} failed", userId, e)
            repo.markFailed(userId, "Sending to intervals.icu failed. Trying again soon.", now + backoff(c.failures), now)
        }
    }

    private fun send(c: IntervalsConnection) {
        val user = c.userId
        // Read first: a change made while this runs has a higher number, and is sent by the next run.
        val seq = repo.workoutSeq(user)
        val time = support.userTime(user)
        val today = time.today
        val maxHr = time.profile.maxHr
        val zones = garminHealth.hrZones(user)
        val coming = plans.workoutsBetween(user, today, today.plus(DAYS_AHEAD, DateTimeUnit.DAY))
        val chosen = repo.chosen(user)
        val planned = coming.filter { it.status == ScheduledWorkoutStatus.PLANNED && it in chosen }
        val (sendable, notSendable) = planned.partition { WorkoutFitFile.problems(it.definition).isEmpty() }
        var sent = repo.sent(user).associateBy { it.workoutId }
        val key = key(c)
        val now = now()
        if (justTurnedOn(c, key)) {
            // Those already in Garmin's days were passed over: put on the calendar anew, they go.
            val near = sent.values.filter { it.scheduledOn >= today && it.scheduledOn <= today.plus(GARMIN_DAYS, DateTimeUnit.DAY) }
            client.delete(key, near.map(::doomed))
            repo.forget(user, near.map { it.workoutId })
            sent = sent - near.map { it.workoutId }.toSet()
        }

        val changed = sendable.map { it to hash(it, maxHr, zones) }.filter { (w, hash) -> sent[UUID.fromString(w.id)]?.contentHash != hash }
        changed.chunked(CHUNK).forEach { chunk ->
            val saved = client.upsert(key, chunk.map { (w, _) -> event(w, maxHr, zones, now) }).associate { it.externalId to it.id }
            repo.markSent(user, chunk.map { (w, hash) -> SentWorkout(UUID.fromString(w.id), w.scheduledOn, hash, saved[w.id]) }, now)
        }

        // Taken off: no longer planned (deleted, skipped, of a plan given up), or no longer chosen. Done ones stay, as intervals.icu pairs them.
        val stays = sendable.map { UUID.fromString(it.id) }.toSet() +
            coming.filter { it.status == ScheduledWorkoutStatus.COMPLETED }.map { UUID.fromString(it.id) }
        val doomed = sent.values.filter { it.scheduledOn >= today && it.workoutId !in stays }
        doomed.chunked(CHUNK).forEach { chunk ->
            client.delete(key, chunk.map(::doomed))
            repo.forget(user, chunk.map { it.workoutId })
        }
        repo.forgetBefore(user, today.minus(KEEP_PAST_DAYS, DateTimeUnit.DAY))
        repo.markChecked(user, seq, notSendable.size, changed.isNotEmpty() || doomed.isNotEmpty(), now)
        if (changed.isNotEmpty() || doomed.isNotEmpty()) {
            log.info("intervals.icu: sent {} and took off {} workouts for {}", changed.size, doomed.size, user)
        }
    }

    /** Keeps whether intervals.icu passes workouts on to Garmin, and says whether that was turned on since the last look. */
    private fun justTurnedOn(c: IntervalsConnection, key: String): Boolean {
        val on = try {
            client.athlete(key).garminUpload
        } catch (e: IntervalsException.KeyRefused) {
            throw e
        } catch (e: IntervalsException) {
            return false // as it was; the workouts matter more
        } ?: return false
        if (on != c.garminUpload) repo.markGarminUpload(c.userId, on)
        return on && c.garminUpload == false
    }

    /** The workout as a FIT file, named as in the app: the calendar gives the date. */
    private fun event(w: ScheduledWorkoutDto, maxHr: Int?, zones: HrZones?, now: Instant): IntervalsEvent {
        val d = w.definition
        // The same workout gives the same number until it changes, as for the file to copy by cable.
        val serial = CRC32().apply { update("${w.id}:${w.version}".toByteArray()) }.value.coerceAtLeast(1)
        val bytes = WorkoutFitFile.encode(d, d.name, serial, java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()), maxHr, zones)
        val slug = d.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-').ifEmpty { "workout" }
        return IntervalsEvent(
            startDateLocal = "${w.scheduledOn}T00:00:00",
            name = d.name,
            type = type(d.sport),
            filename = "${w.scheduledOn}-$slug.fit",
            fileContentsBase64 = Base64.getEncoder().encodeToString(bytes),
            externalId = w.id,
        )
    }

    private fun doomed(w: SentWorkout) = DoomedEvent(id = w.eventId, externalId = w.workoutId.toString().takeIf { w.eventId == null })

    private fun key(c: IntervalsConnection) = cipher!!.decrypt(c.apiKeyEnc, purpose(c.userId))

    private fun <T> withLock(userId: UUID, block: () -> T): T {
        val lock = lockOf(userId)
        if (!lock.tryLock(LOCK_WAIT.inWholeSeconds, TimeUnit.SECONDS)) {
            throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "Busy", "Workouts are being sent to intervals.icu. Try again in a moment.")
        }
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    private fun lockOf(userId: UUID) = locks.computeIfAbsent(userId) { ReentrantLock() }

    private fun now(): Instant = clock.instant().toKotlinInstant()

    companion object {
        /** A year ahead, as far as a workout can be planned, and a little more. */
        private const val DAYS_AHEAD = 370
        private const val KEEP_PAST_DAYS = 30
        /** How far ahead intervals.icu sends to Garmin, about. */
        private const val GARMIN_DAYS = 8
        private const val CHUNK = 50
        private const val MAX_KEY_LENGTH = 200
        private val RECHECK_EVERY = 1.hours
        private val MIN_WAIT = 1.minutes
        private val LOCK_WAIT = 30.seconds
        const val KEY_REFUSED_TEXT = "intervals.icu no longer accepts your key. Connect again with a new one."

        /** What went into the file. A new [FORMAT] sends everything again. */
        private const val FORMAT = "fit-1"

        /** Garmin's zones count only once there are some, so files made without them aren't all sent again. */
        private fun hash(w: ScheduledWorkoutDto, maxHr: Int?, zones: HrZones?): String {
            val definition = ContractsJson.encodeToString(WorkoutDefinition.serializer(), w.definition)
            return sha256("$FORMAT|${w.scheduledOn}|$maxHr|${zones?.let { "$it|" } ?: ""}$definition".toByteArray()).joinToString("") { "%02x".format(it) }
        }

        /** 2, 4, 8 ... minutes, an hour at most. */
        private fun backoff(failures: Int): Duration = min(60, 1 shl (failures + 1).coerceAtMost(6)).minutes

        private fun purpose(user: UUID) = "intervals/api-key/$user"

        /** intervals.icu's activity types; others are read from the file. */
        private fun type(sport: Sport): String? = when (sport) {
            Sport.RUNNING -> "Run"
            Sport.CYCLING -> "Ride"
            Sport.SWIMMING -> "Swim"
            Sport.WALKING -> "Walk"
            Sport.HIKING -> "Hike"
            Sport.STRENGTH -> "WeightTraining"
            Sport.MULTISPORT, Sport.OTHER -> null
        }
    }
}

/** Runs [IntervalsService.runDue] every minute. */
@Configuration
@EnableScheduling
@ConditionalOnBooleanProperty(name = ["fitplatform.intervals.sync-schedule"], matchIfMissing = true)
class IntervalsSchedule(private val intervals: IntervalsService) {
    @Scheduled(initialDelay = 45, fixedDelay = 60, timeUnit = TimeUnit.SECONDS)
    fun run() = intervals.runDue()
}
