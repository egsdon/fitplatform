package io.fitplatform.backend.integration.garmin

import io.fitplatform.backend.profile.ProfileRepository
import java.time.Clock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.EnumMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Garmin's health numbers, an extra to the activities: without them the activities still come.
 * - The last few days: every hour, and when the app opens if the last time was over 15 minutes ago.
 * - Heart rate zones, fitness age and the first day of Garmin's week: every 6 hours. Garmin's maximum and resting heart rate go into the profile when they change, and
 *   a new weight when one arrives; what you type there stays until Garmin has something newer.
 * - The year before: a month of each kind on each scheduled run, newest first.
 * Called by [GarminSyncService], one run at a time for each person.
 */
@Component
class GarminHealthSync(
    private val reader: GarminHealthReader,
    private val repo: GarminHealthRepository,
    private val profiles: ProfileRepository,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** What was asked for one person since the server started. */
    private class Asked {
        @Volatile
        var recentAt: Instant? = null

        @Volatile
        var zonesDue: Instant? = null

        /** A kind that failed for another reason than the key or a limit waits this long before its history is asked again. */
        val historyPausedUntil = EnumMap<GarminHealthKind, Instant>(GarminHealthKind::class.java)
    }

    private val asked = ConcurrentHashMap<UUID, Asked>()

    /** Connecting again starts over: everything is asked for on the next run. */
    fun reset(userId: UUID) {
        asked.remove(userId)
    }

    /**
     * [scheduled] runs also fill in the history while [canDoMore] says so. Rethrows only what stops the whole sync:
     * a refused key, or being told to slow down.
     */
    fun run(userId: UUID, scheduled: Boolean, canDoMore: () -> Boolean) {
        val at = asked.computeIfAbsent(userId) { Asked() }
        val now = now()
        val today = today(userId)
        val recentDue = at.recentAt.let { it == null || now - it >= if (scheduled) RECENT_EVERY else RECENT_ON_OPEN }
        if (recentDue) {
            at.recentAt = now
            val from = today.minusDays(RECENT_DAYS - 1)
            GarminHealthKind.entries.forEach { kind -> safely(at, kind) { ask(userId, kind, if (kind == GarminHealthKind.WEIGHT) today.minusDays(WEIGHT_RECENT_DAYS - 1) else from, today) } }
            safely(at, null) { weightToProfile(userId) }
        }
        if (at.zonesDue.let { it == null || now >= it }) {
            at.zonesDue = now + ZONES_EVERY
            safely(at, null) { zones(userId) }
            safely(at, null) { reader.fitnessAge(userId, today)?.let { repo.saveFitnessAge(userId, it, now()) } }
            safely(at, null) { reader.weekStartsOn(userId)?.let { repo.saveWeekStartsOn(userId, it, now()) } }
        }
        if (!scheduled) return
        val oldest = today.minusDays(HISTORY_DAYS)
        for (kind in GarminHealthKind.entries) {
            if (!canDoMore()) return
            if (at.historyPausedUntil[kind]?.let { now < it } == true) continue
            val before = repo.askedFrom(userId, kind) ?: today.minusDays(RECENT_DAYS - 1)
            if (before <= oldest) continue
            val start = maxOf(before.minusDays(kind.chunkDays()), oldest)
            val ok = safely(at, kind) { ask(userId, kind, start, before.minusDays(1)) }
            if (ok) repo.saveAskedFrom(userId, kind, start, now())
        }
    }

    private fun ask(userId: UUID, kind: GarminHealthKind, from: LocalDate, to: LocalDate) {
        val now = now()
        val count = when (kind) {
            GarminHealthKind.SLEEP -> reader.sleep(userId, from, to).also { repo.saveSleep(userId, it, now) }.size
            GarminHealthKind.HRV -> reader.hrv(userId, from, to).also { repo.saveHrv(userId, it, now) }.size
            GarminHealthKind.SUMMARY -> reader.summaries(userId, from, to).also { repo.saveSummaries(userId, it, now) }.size
            GarminHealthKind.WEIGHT -> reader.weight(userId, from, to).also { repo.saveWeights(userId, it, now) }.size
        }
        if (count > 0 && to < today(userId).minusDays(RECENT_DAYS)) log.info("Garmin has {} for {} days from {} to {}", kind.name.lowercase(), count, from, to)
    }

    /** A weight newer than the one last put in the profile goes there; one typed in the app stays until then. */
    private fun weightToProfile(userId: UUID) {
        val newest = repo.newestWeight(userId) ?: return
        if (repo.weightAppliedOn(userId)?.let { newest.day <= it } == true) return
        repo.saveWeightAppliedOn(userId, newest.day, now())
        if (repo.applyToProfile(userId, maxHr = null, restingHr = null, weightKg = newest.kg, now())) log.info("Profile weight from Garmin, of {}", newest.day)
    }

    /** Garmin's zones, and its maximum and resting heart rate in the profile when they changed. */
    private fun zones(userId: UUID) {
        val fresh = reader.zones(userId) ?: return
        val old = repo.zones(userId)
        repo.saveZones(userId, fresh, now())
        if (old == null || old.maxHr != fresh.maxHr || old.restingHr != fresh.restingHr) {
            if (repo.applyToProfile(userId, fresh.maxHr, fresh.restingHr, weightKg = null, now())) log.info("Profile heart rates from Garmin's zones")
        }
    }

    /** Runs [block]; false when it failed, which the next run tries again. A refused key or a limit stops the sync. */
    private fun safely(at: Asked, kind: GarminHealthKind?, block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: GarminApiException) {
        if (e.reason == GarminApiException.Reason.KEY_REFUSED || e.reason == GarminApiException.Reason.RATE_LIMITED) throw e
        log.warn("No {} from Garmin: {}", kind?.name?.lowercase() ?: "health data", e.message)
        if (kind != null) at.historyPausedUntil[kind] = now() + HISTORY_PAUSE
        false
    }

    /** Garmin files days by the user's own calendar. */
    private fun today(userId: UUID): LocalDate {
        val zone = profiles.find(userId)?.timezone?.let {
            try {
                ZoneId.of(it)
            } catch (_: DateTimeException) {
                null
            }
        } ?: ZoneOffset.UTC
        return LocalDate.now(clock.withZone(zone))
    }

    private fun GarminHealthKind.chunkDays(): Long = if (this == GarminHealthKind.SUMMARY) 366 else CHUNK_DAYS

    private fun now(): Instant = clock.instant().toKotlinInstant()

    private companion object {
        val RECENT_EVERY = 1.hours
        val RECENT_ON_OPEN = 15.minutes
        val ZONES_EVERY = 6.hours
        val HISTORY_PAUSE = 6.hours

        /** Today and the two days before: a night is filed under the morning, and Garmin reworks a day as it syncs. */
        const val RECENT_DAYS = 3L
        const val WEIGHT_RECENT_DAYS = 14L

        /** A year of Progress and the days before its first week. */
        const val HISTORY_DAYS = 371L

        /** Garmin answers for at most 31 days at once for sleep and Body Battery reports; the same is assumed for the rest. */
        const val CHUNK_DAYS = 31L
    }
}
