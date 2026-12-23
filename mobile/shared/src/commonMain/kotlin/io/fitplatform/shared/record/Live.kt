package io.fitplatform.shared.record

import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveHeardDto
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.domain.AppError
import io.fitplatform.domain.FriendGamesRepository
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.RecordSettings
import io.fitplatform.domain.SafetyRepository
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.friends_said
import io.fitplatform.shared.resources.live_chased
import io.fitplatform.shared.resources.live_coffee
import io.fitplatform.shared.resources.live_faster
import io.fitplatform.shared.resources.live_go
import io.fitplatform.shared.resources.live_legend
import io.fitplatform.shared.resources.live_strong
import io.fitplatform.shared.uiText
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tells friends how far one run is, twice a minute, and brings back what they shout. A lost connection only skips a turn. */
internal class LiveShow(
    private val games: FriendGamesRepository,
    private val scope: CoroutineScope,
    private val startedAt: Instant,
    /** Gone on with after a break: what was shouted before it is not said again. */
    private var silent: Boolean,
    /** Metres and seconds so far. */
    private val now: () -> Pair<Double, Int>,
    private val heard: suspend (LiveHeardDto) -> Unit,
) {
    private var last = 0L
    private var told = false
    private val job: Job = scope.launch {
        while (true) {
            if (!tell()) break
            delay(EVERY)
        }
    }

    private fun update(done: Boolean) = now().let { (m, s) -> LiveUpdateRequest(startedAt, m, s, last, done) }

    /** False when there is no use in going on: friends can't see it. */
    private suspend fun tell(): Boolean {
        when (val r = games.live(update(false))) {
            is Outcome.Success -> {
                told = true
                val new = r.value.cheers.filter { it.n > last }
                last = maxOf(last, new.maxOfOrNull { it.n } ?: 0)
                if (!silent) new.forEach { heard(it) }
                silent = false
            }
            is Outcome.Failure -> if (r.error != AppError.Network && (r.error as? AppError.Server)?.status?.let { it >= 500 } != true) return false
        }
        return true
    }

    /** The run is over. Unsaid, the server notices by itself after some minutes. */
    fun end() {
        job.cancel()
        if (!told) return
        val over = update(true)
        scope.launch { games.live(over) }
    }

    private companion object {
        val EVERY = 30.seconds
    }
}

/** Tells the page someone at home looks at how a run goes, and that it is over, for as long as it takes. */
internal class SafetyShow(private val safety: SafetyRepository, private val settings: RecordSettings, private val scope: CoroutineScope, private val now: () -> SafetyRunRequest) {
    private val job: Job = scope.launch {
        while (true) {
            safety.tell(now())
            delay(EVERY)
        }
    }

    fun end(at: Instant) {
        job.cancel()
        settings.safetyOwed = now().copy(lat = null, lng = null, doneAt = at)
        scope.launch {
            repeat(TRIES) {
                if (settle(safety, settings)) return@launch
                delay(EVERY)
            }
        }
    }

    companion object {
        private val EVERY = 60.seconds
        private const val TRIES = 30

        /** Says that the last run is over, if that wasn't heard yet. False without a connection. */
        suspend fun settle(safety: SafetyRepository, settings: RecordSettings): Boolean {
            val owed = settings.safetyOwed ?: return true
            val r = safety.tell(owed)
            if (r is Outcome.Failure && (r.error == AppError.Network || (r.error as? AppError.Server)?.status?.let { it >= 500 } == true)) return false
            if (settings.safetyOwed == owed) settings.safetyOwed = null
            return true
        }
    }
}

internal object LiveTalk {
    fun words(c: LiveCheer) = when (c) {
        LiveCheer.GO -> Res.string.live_go
        LiveCheer.STRONG -> Res.string.live_strong
        LiveCheer.FASTER -> Res.string.live_faster
        LiveCheer.COFFEE -> Res.string.live_coffee
        LiveCheer.LEGEND -> Res.string.live_legend
        LiveCheer.CHASED -> Res.string.live_chased
    }

    /** "Ana: Coffee is waiting!" */
    fun line(h: LiveHeardDto): UiText = uiText(Res.string.friends_said, h.name, uiText(words(h.cheer)))
}
