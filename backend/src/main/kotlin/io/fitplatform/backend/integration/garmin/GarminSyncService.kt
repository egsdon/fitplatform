package io.fitplatform.backend.integration.garmin

import io.fitplatform.backend.activity.ActivityImportService
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.integration.IntegrationRepository
import io.fitplatform.backend.integration.StoredStatus
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ImportStatus
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.integration.AccessTier
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.GarminSyncDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.time.toKotlinDuration
import kotlin.time.toKotlinInstant
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Brings the owner's activities over from Garmin with their Personal API key: asks for the newest, downloads each
 * original file that isn't here yet, and imports it like an upload. The older ones follow, newest first, a few per
 * run. Garmin's own VO2max comes along. Runs on a schedule ([GarminSyncSchedule]) and when an app asks ([checkNow]), one at a time.
 *
 * One key reads one person's data, so this is for one account: the server's only allowed email.
 */
@Service
class GarminSyncService(
    private val props: GarminProperties,
    private val connection: GarminConnectionService,
    private val client: GarminPersonalClient,
    private val keys: GarminKeys,
    private val repo: GarminSyncRepository,
    private val integrations: IntegrationRepository,
    private val imports: ActivityImportService,
    private val health: GarminHealthSync,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val lock = ReentrantLock()

    /** Nothing is asked of Garmin before this: it said to slow down, or refused the key. */
    @Volatile
    private var pausedUntil: Instant? = null

    @Volatile
    private var lastCheck: Instant? = null

    @Volatile
    private var keyChecked = false

    /** When Garmin is next asked for its newest VO2max; after a new activity, on the very next run. */
    @Volatile
    private var vo2maxDue: Instant? = null

    /** How much one run may do, and how gently. */
    private inner class Budget(var downloads: Int, val limit: Duration, val pause: Duration) {
        private val started = TimeSource.Monotonic.markNow()
        val spent: Boolean get() = downloads <= 0 || started.elapsedNow() > limit

        /** For what can wait (older activities, retries): also over as soon as an app asks for the newest. */
        val spentForOlder: Boolean get() = spent || lock.hasQueuedThreads()
    }

    /** An app was opened or pulled to refresh: the newest activities, in the time someone will wait. */
    fun checkNow(userId: UUID): GarminSyncDto {
        if (!active(userId)) return GarminSyncDto(checked = false, imported = 0)
        // Still busy after this long: the scheduled run is at the newest ones itself.
        if (!lock.tryLock(LOCK_WAIT.inWholeSeconds, TimeUnit.SECONDS)) return GarminSyncDto(checked = true, imported = 0)
        try {
            val now = now()
            if (paused(now)) return GarminSyncDto(checked = false, imported = 0)
            if (lastCheck?.let { now - it < CHECK_AT_MOST_EVERY } == true) return GarminSyncDto(checked = true, imported = 0)
            return run(userId, Budget(downloads = 10, limit = 15.seconds, pause = Duration.ZERO), scheduled = false)
        } finally {
            lock.unlock()
        }
    }

    fun runDue() {
        if (!keys.any) return
        val owner = connection.personalOwner() ?: return checkKeyOnce()
        if (!active(owner) || !lock.tryLock()) return
        try {
            if (!paused(now())) run(owner, Budget(downloads = 20, limit = 8.minutes, pause = props.downloadPause.toKotlinDuration()), scheduled = true)
        } finally {
            lock.unlock()
        }
    }

    /** Nobody has signed up yet: says in the log whether Garmin accepts the key, for infra/server/garmin-key.sh. */
    private fun checkKeyOnce() {
        if (keyChecked) return
        keyChecked = true
        try {
            client.renewToken()
        } catch (e: GarminApiException) {
            log.warn("Garmin sync stopped: {}", e.message)
        }
    }

    /**
     * Turns the sync on (again), after checking that Garmin accepts the key. There is no page to sign in on, so the
     * address goes straight back to the app with the result.
     */
    fun connect(userId: UUID): ConnectIntegrationDto {
        val now = now()
        return try {
            client.renewToken()
            startOver(userId, now)
            ConnectIntegrationDto(connection.appReturn("connected", null).toString())
        } catch (e: GarminApiException) {
            // Asked to connect, so a refused key shows as "connect again" even after a disconnect.
            if (e.reason == GarminApiException.Reason.KEY_REFUSED) integrations.connectWithoutTokens(userId, PROVIDER, AccessTier.PERSONAL, now)
            onError(userId, e, now)
            ConnectIntegrationDto(connection.appReturn("error", "provider_error").toString())
        }
    }

    /** Checks a key given in the app with Garmin, keeps it encrypted, and turns the sync on. A refused one changes nothing. */
    fun connectWithKey(userId: UUID, apiKey: String): IntegrationDto {
        if (!keys.accepts(userId)) throw connection.notConfigured()
        val key = apiKey.trim()
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH || key.any { it.code !in 33..126 }) {
            throw ApiException.validation(listOf(FieldError("apiKey", "INVALID", "Paste the whole key from Garmin Connect")))
        }
        try {
            client.switchTo(key) { keys.save(userId, key, clock.instant()) }
        } catch (e: GarminApiException) {
            log.warn("A Garmin key given in the app didn't work: {}", e.message)
            throw if (e.reason == GarminApiException.Reason.KEY_REFUSED) {
                ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.GARMIN_KEY_REFUSED, "Garmin didn't accept the key", "Create a new key in Garmin Connect and copy all of it.")
            } else {
                ApiException(HttpStatus.BAD_GATEWAY, ErrorCodes.GARMIN_UNAVAILABLE, "Garmin couldn't be reached", "Try again in a few minutes.")
            }
        }
        startOver(userId, now())
        return connection.status(userId)
    }

    private fun startOver(userId: UUID, now: Instant) {
        integrations.connectWithoutTokens(userId, PROVIDER, AccessTier.PERSONAL, now)
        // Through the history again: a disconnect can have cut a run short. What is here already is passed over.
        repo.saveHistory(userId, GarminHistory(), now)
        pausedUntil = null
        lastCheck = null
        vo2maxDue = null
        health.reset()
    }

    private fun active(userId: UUID) =
        connection.personalOwner() == userId && integrations.find(userId, PROVIDER)?.status != StoredStatus.DISCONNECTED

    private fun paused(now: Instant) = pausedUntil?.let { now < it } == true

    private fun run(userId: UUID, budget: Budget, scheduled: Boolean): GarminSyncDto {
        val start = now()
        integrations.connectIfNew(userId, PROVIDER, AccessTier.PERSONAL, start)
        val count = Count()
        val error = try {
            val started = repo.history(userId) != null
            if (started) newest(userId, budget, count)
            if (scheduled || !started) older(userId, budget, count)
            if (scheduled) repo.failed(userId, MAX_ATTEMPTS, limit = 5, now()).forEach { if (!budget.spentForOlder) fetch(userId, it, budget, count) }
            vo2max(userId, budget, count, scheduled)
            if (active(userId)) health.run(userId, scheduled) { !budget.spentForOlder }
            null
        } catch (e: GarminApiException) {
            e
        }
        lastCheck = start
        if (error == null) integrations.markSynced(userId, PROVIDER, now()) else onError(userId, error, now())
        if (count.imported > 0) log.info("Imported {} activities from Garmin", count.imported)
        return GarminSyncDto(checked = error == null, imported = count.imported)
    }

    private class Count(var imported: Int = 0, var failedInARow: Int = 0)

    /** From the newest back to the first one already known. */
    private fun newest(userId: UUID, budget: Budget, count: Count) {
        var skip = 0
        while (true) {
            val page = client.activities(skip, PAGE, until = null)
            val known = repo.known(userId, page.map { it.id })
            for (a in page) {
                if (a.id in known) continue
                if (budget.spent) {
                    // More new ones than one run takes: go through the history again, so none is missed.
                    repo.saveHistory(userId, GarminHistory(), now())
                    repo.saveTrainingEffects(userId, page.filter { it.hasEffect })
                    return
                }
                fetch(userId, a.id, budget, count)
            }
            // After the downloads, so the new ones get theirs too.
            repo.saveTrainingEffects(userId, page.filter { it.hasEffect })
            if (known.isNotEmpty() || page.size < PAGE) return
            skip += PAGE
        }
    }

    private fun older(userId: UUID, budget: Budget, count: Count) {
        var at = repo.history(userId) ?: GarminHistory()
        repeat(PAGES_PER_RUN) {
            if (at.done || budget.spentForOlder) return
            val page = client.activities(at.skip, PAGE, at.before)
            val known = repo.known(userId, page.map { it.id })
            // Saved before the downloads: from here on the newest are looked for too.
            repo.saveHistory(userId, at, now())
            for (a in page) {
                if (a.id in known) continue
                if (budget.spentForOlder) {
                    repo.saveTrainingEffects(userId, page.filter { it.hasEffect })
                    return // this page again next time
                }
                fetch(userId, a.id, budget, count)
            }
            repo.saveTrainingEffects(userId, page.filter { it.hasEffect })
            val oldest = page.mapNotNull { it.startedOn }.minOrNull()
            at = when {
                page.size < PAGE -> at.copy(done = true)
                oldest == null || oldest == at.before -> at.copy(skip = at.skip + PAGE)
                else -> GarminHistory(before = oldest)
            }
            repo.saveHistory(userId, at, now())
        }
    }

    /**
     * Garmin's own VO2max: the newest after a new activity and every few hours, and the past year or so a few months
     * a run. An extra: without it the activities still come.
     */
    private fun vo2max(userId: UUID, budget: Budget, count: Count, scheduled: Boolean) {
        val now = now()
        val due = vo2maxDue.let { it == null || now >= it }
        if (count.imported == 0 && !(scheduled && due) || !active(userId)) return
        try {
            val today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)
            val oldest = today.minusDays(VO2MAX_HISTORY_DAYS)
            // From two weeks before the last one known, so days Garmin reworked, or missed while it was down, come too.
            val recent = maxOf((repo.lastVo2maxDay(userId) ?: today).minusDays(VO2MAX_AGAIN_DAYS), oldest)
            var from = recent
            while (from <= today && (from == recent || !budget.spent)) {
                askVo2max(userId, from, minOf(from.plusDays(VO2MAX_CHUNK_DAYS - 1), today))
                from = from.plusDays(VO2MAX_CHUNK_DAYS)
            }
            // Garmin can be minutes behind with an activity that has just come in: once more on the next run.
            vo2maxDue = if (count.imported > 0) now else now + VO2MAX_EVERY
            var before = repo.vo2maxFrom(userId) ?: recent
            var chunks = 0
            while (scheduled && before > oldest && chunks++ < VO2MAX_CHUNKS_PER_RUN && !budget.spentForOlder) {
                val start = maxOf(before.minusDays(VO2MAX_CHUNK_DAYS), oldest)
                askVo2max(userId, start, before.minusDays(1))
                before = start
                repo.saveVo2maxFrom(userId, start)
            }
            if (before > oldest) vo2maxDue = now
        } catch (e: GarminApiException) {
            if (e.reason == GarminApiException.Reason.KEY_REFUSED || e.reason == GarminApiException.Reason.RATE_LIMITED) throw e
            log.warn("No VO2max from Garmin: {}", e.message)
            vo2maxDue = now + VO2MAX_EVERY
        }
    }

    private fun askVo2max(userId: UUID, from: LocalDate, to: LocalDate) {
        val values = client.vo2max(from, to)
        repo.saveVo2max(userId, values, now())
        if (values.isNotEmpty()) log.info("Garmin has a VO2max for {} days from {} to {}", values.size, from, to)
    }

    private fun fetch(userId: UUID, garminId: Long, budget: Budget, count: Count) {
        if (!active(userId)) budget.downloads = 0 // disconnected meanwhile
        if (budget.downloads <= 0) return
        budget.downloads--
        if (budget.pause > Duration.ZERO) Thread.sleep(budget.pause.inWholeMilliseconds)
        val result = try {
            import(userId, garminId, client.download(garminId)).also { count.failedInARow = 0 }
        } catch (e: GarminApiException) {
            when (e.reason) {
                GarminApiException.Reason.NOT_FOUND -> GarminResult.NO_FILE
                GarminApiException.Reason.UNAVAILABLE -> {
                    // One bad file doesn't hold up the rest; several in a row mean Garmin is down.
                    if (++count.failedInARow >= 3) throw e
                    GarminResult.FAILED
                }
                else -> throw e
            }
        }
        repo.record(userId, garminId, result, now())
        if (result == GarminResult.IMPORTED) count.imported++
    }

    private fun import(userId: UUID, garminId: Long, file: ByteArray): GarminResult = try {
        val items = imports.import(userId, "garmin-$garminId.zip", file, ActivitySource.GARMIN).items
        when {
            items.any { it.status == ImportStatus.IMPORTED } -> GarminResult.IMPORTED
            items.any { it.status == ImportStatus.DUPLICATE } -> GarminResult.DUPLICATE
            else -> GarminResult.UNREADABLE
        }
    } catch (_: ApiException) {
        GarminResult.NO_FILE // no FIT file in it
    } catch (e: RuntimeException) {
        log.warn("Importing Garmin activity {} failed", garminId, e)
        GarminResult.FAILED
    }

    private fun onError(userId: UUID, e: GarminApiException, now: Instant) {
        log.warn("Garmin sync stopped: {}", e.message)
        when (e.reason) {
            GarminApiException.Reason.KEY_REFUSED -> {
                pausedUntil = now + KEY_PAUSE
                integrations.connectIfNew(userId, PROVIDER, AccessTier.PERSONAL, now)
                integrations.markNeedsReauth(userId, PROVIDER, KEY_REFUSED_TEXT + if (keys.accepts(userId)) "paste it in Settings." else "put it on the server.", now)
            }
            GarminApiException.Reason.RATE_LIMITED -> {
                pausedUntil = now + (e.retryAfter?.toKotlinDuration() ?: LIMIT_PAUSE).coerceIn(1.minutes, 24.hours)
                integrations.markError(userId, PROVIDER, "Garmin asked this server to slow down. It tries again later by itself.", now)
            }
            else -> integrations.markError(userId, PROVIDER, "Garmin didn't answer as expected. This server tries again by itself.", now)
        }
    }

    private fun now(): Instant = clock.instant().toKotlinInstant()

    private companion object {
        val PROVIDER = GarminConnectionService.PROVIDER
        const val PAGE = 50
        const val MAX_KEY_LENGTH = 4000
        const val PAGES_PER_RUN = 5
        const val MAX_ATTEMPTS = 6
        val LOCK_WAIT = 10.seconds
        val CHECK_AT_MOST_EVERY = 30.seconds
        val LIMIT_PAUSE = 30.minutes
        val KEY_PAUSE = 6.hours
        val VO2MAX_EVERY = 6.hours

        /** A year of progress, and the weeks before it that its first weeks look back on. */
        const val VO2MAX_HISTORY_DAYS = 460L
        const val VO2MAX_AGAIN_DAYS = 13L

        /** Garmin doesn't say how many days it answers for at once. */
        const val VO2MAX_CHUNK_DAYS = 28L
        const val VO2MAX_CHUNKS_PER_RUN = 4
        const val KEY_REFUSED_TEXT =
            "Garmin no longer accepts your key: it expired or was deleted. Create a new one in Garmin Connect and "
    }
}

/** Runs [GarminSyncService] every 10 minutes; without a Personal API key it does nothing. */
@Configuration
@EnableScheduling
@ConditionalOnBooleanProperty(name = ["fitplatform.garmin.sync-schedule"], matchIfMissing = true)
class GarminSyncSchedule(private val sync: GarminSyncService) {
    @Scheduled(initialDelay = 30, fixedDelay = 600, timeUnit = TimeUnit.SECONDS)
    fun run() = sync.runDue()
}
