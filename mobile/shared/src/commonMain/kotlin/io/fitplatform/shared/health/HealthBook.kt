package io.fitplatform.shared.health

import androidx.compose.runtime.Composable
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.contracts.api.health.HealthRequest
import io.fitplatform.contracts.fit.isPhone
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.HealthRepository
import io.fitplatform.domain.HealthSettings
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.ServerClock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn

/** The phone's own health app: Apple Health, or Health Connect. */
interface HealthStore {
    val apple: Boolean

    /** False where the phone has none. */
    val available: Boolean

    /** Days with something in them, both ends included. */
    suspend fun days(from: LocalDate, to: LocalDate, zone: TimeZone): List<HealthDayDto>

    /** What other apps and watches recorded, never what was typed in or came from this app. */
    suspend fun activities(since: Instant): List<HealthActivityDto>

    /** Saves a run recorded here. */
    suspend fun save(run: ActivitySummary)
}

/** Asks for the health app's data; [onResult] says whether any of it may be used. */
@Composable
expect fun rememberHealthAccess(onResult: (Boolean) -> Unit): () -> Unit

/** Keeps the account and the phone's health app in step, while the app is open: phones don't let it be read otherwise. */
class HealthBook(
    private val store: HealthStore,
    private val repo: HealthRepository,
    private val settings: HealthSettings,
    private val activities: ActivityRepository,
    private val clock: Clock = ServerClock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val _on = MutableStateFlow(settings.since != null)
    val on: StateFlow<Boolean> = _on.asStateFlow()
    val apple: Boolean get() = store.apple
    val available: Boolean get() = store.available
    private val one = Mutex()

    /** Reads it all for the first time. False without a connection, and it stays off. */
    suspend fun connect(): Boolean {
        settings.since = clock.now()
        settings.lastRead = null
        val done = read()
        if (!done) leave()
        _on.value = done
        return done
    }

    /** False without a connection, and it stays on: the days on the server go with it. */
    suspend fun disconnect(): Boolean {
        if (repo.forget() !is Outcome.Success) return false
        leave()
        return true
    }

    /** Signed out. */
    fun leave() {
        settings.since = null
        settings.lastRead = null
        settings.saved = emptySet()
        _on.value = false
    }

    /** Opening the app again and again reads nothing twice. */
    suspend fun look() {
        val last = settings.lastRead
        if (settings.since != null && (last == null || clock.now() - last >= EVERY)) read()
    }

    private suspend fun read(): Boolean = one.withLock {
        val since = settings.since ?: return false
        val now = clock.now()
        // Nights and weights come in late, from a watch that was away; the first time, as far back as phones allow.
        val back = settings.lastRead?.let { (now - it).inWholeDays.toInt() + LATE_DAYS }?.coerceAtMost(FIRST_DAYS) ?: FIRST_DAYS
        val today = clock.todayIn(zone())
        val from = today.minus(DatePeriod(days = back))
        val request = try {
            HealthRequest(store.days(from, today, zone()), store.activities(now - back.days))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        val sent = repo.send(request) as? Outcome.Success ?: return false
        settings.lastRead = now
        if (sent.value > 0) activities.sync()
        save(since)
        true
    }

    /** What was recorded here since it was switched on, each once. */
    private suspend fun save(since: Instant) {
        val saved = settings.saved
        val new = activities.observe(Sport.RUNNING).first().filter { it.startAt >= since && it.device?.isPhone == true && it.id !in saved }
        for (run in new) {
            try {
                store.save(run)
                settings.saved += run.id
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not allowed, or not now: tried again next time.
            }
        }
    }

    private companion object {
        val EVERY = 10.minutes
        const val LATE_DAYS = 2
        const val FIRST_DAYS = 28
    }
}
