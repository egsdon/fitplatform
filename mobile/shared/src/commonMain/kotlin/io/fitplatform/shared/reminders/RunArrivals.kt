package io.fitplatform.shared.reminders

import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.domain.ActivityRepository
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.ReminderSettings
import io.fitplatform.domain.ServerClock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * What a watch brought in while the app wasn't looking: greeted once, and counted on the feed's tab until the feed is
 * opened. What this app recorded was seen already, and a history that comes in when a watch is connected is old news.
 */
class RunArrivals(private val activities: ActivityRepository, private val settings: ReminderSettings, private val clock: Clock = ServerClock) {
    // The first look starts from now.
    private val greeted = MutableStateFlow(settings.arrivalsGreeted() ?: clock.now().also(settings::greetArrivals))
    private val inFeed = MutableStateFlow(settings.arrivalsInFeed() ?: clock.now().also(settings::seeArrivalsInFeed))

    /** Not greeted yet, the newest first. */
    val toGreet: Flow<List<ActivitySummary>> = since(greeted)

    /** Not looked at in the feed yet. */
    val newInFeed: Flow<List<ActivitySummary>> = since(inFeed)

    private fun since(mark: Flow<Instant>) = combine(activities.observe(), mark) { all, after ->
        val now = clock.now()
        all.filter { (it.source == ActivitySource.GARMIN || it.source == ActivitySource.HEALTH) && !it.hidden && it.end > after && now - it.end < OLD }
    }.distinctUntilChanged()

    fun greeted(runs: List<ActivitySummary>) {
        val end = maxOf(runs.maxOfOrNull { it.end } ?: return, greeted.value)
        greeted.value = end
        settings.greetArrivals(end)
    }

    fun seenInFeed(runs: List<ActivitySummary>) {
        val end = maxOf(runs.maxOfOrNull { it.end } ?: return, inFeed.value)
        inFeed.value = end
        settings.seeArrivalsInFeed(end)
    }

    /** Signed out: the next account starts from now. */
    fun forget() {
        val now = clock.now()
        greeted.value = now
        inFeed.value = now
        settings.greetArrivals(now)
        settings.seeArrivalsInFeed(now)
    }

    private companion object {
        /** A watch that synced days late. */
        val OLD = 2.days

        /** To the millisecond, as the marks are kept: a finer one would look new again after a restart. */
        val ActivitySummary.end: Instant get() = Instant.fromEpochMilliseconds((startAt + (elapsedS ?: movingS ?: 0.0).seconds).toEpochMilliseconds())
    }
}
