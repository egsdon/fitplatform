package io.fitplatform.shared

import io.fitplatform.data.push.PushHandler
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext
import kotlin.time.Duration.Companion.seconds

/**
 * Apple's push callbacks, handed over by the app delegate (`IosPush.shared` in Swift). Pushes are background
 * notifications: nothing shows, and no permission is asked for.
 */
object IosPush {
    private val scope = MainScope()
    private val push: PushHandler get() = GlobalContext.get().get()

    /** [hex] is the device token, as hex digits. */
    fun tokenReceived(hex: String) = push.tokenReceived(hex)

    /** [done] gets whether anything new came in. iOS gives the app 30 seconds in all. */
    fun received(type: String?, done: (Boolean) -> Unit) {
        scope.launch {
            val refreshed = withTimeoutOrNull(25.seconds) { push.received(type) } ?: false
            done(refreshed)
        }
    }
}
