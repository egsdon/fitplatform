package io.fitplatform.shared

import io.fitplatform.data.push.PushHandler
import io.fitplatform.shared.reminders.BackgroundCheck
import io.fitplatform.shared.reminders.RunNews
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.mp.KoinPlatform
import kotlin.time.Duration.Companion.seconds

/**
 * Apple's push callbacks, handed over by the app delegate (`IosPush.shared` in Swift). Pushes are background
 * notifications: nothing shows, and no permission is asked for.
 */
object IosPush {
    private val scope = MainScope()
    private val push: PushHandler get() = KoinPlatform.getKoin().get()

    /** [hex] is the device token, as hex digits. */
    fun tokenReceived(hex: String) = push.tokenReceived(hex)

    /** [done] gets whether anything new came in. iOS gives the app 30 seconds in all. */
    fun received(type: String?, done: (Boolean) -> Unit) {
        scope.launch {
            val refreshed = withTimeoutOrNull(25.seconds) { push.received(type).also { if (it) KoinPlatform.getKoin().get<RunNews>().tell() } } ?: false
            done(refreshed)
        }
    }
}

/**
 * iOS's background refresh, handed over by the app (`IosBackground.shared` in Swift): the check for new runs
 * ([BackgroundCheck]). iOS gives it about 30 seconds and may stop it sooner, through [stop].
 */
object IosBackground {
    private val scope = MainScope()
    private var job: Job? = null

    /** [done] gets whether anything new came in; it is called also when stopped. */
    fun check(done: (Boolean) -> Unit) {
        job?.cancel()
        job = scope.launch {
            var found = false
            try {
                found = withTimeoutOrNull(25.seconds) { KoinPlatform.getKoin().get<BackgroundCheck>().run() } ?: false
            } finally {
                done(found)
            }
        }
    }

    fun stop() {
        job?.cancel()
    }
}
