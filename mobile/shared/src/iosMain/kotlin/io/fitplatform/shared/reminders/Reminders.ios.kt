package io.fitplatform.shared.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.fitplatform.domain.ServerClock
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.time.Clock
import kotlinx.coroutines.launch
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter

/** iOS asks once; after a "Don't Allow" it answers no until notifications are turned on in Settings. */
@Composable
actual fun rememberAskToNotify(onResult: (Boolean) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onResult)
    return remember(scope) { { scope.launch { latest(askToNotify()) } } }
}

private suspend fun askToNotify(): Boolean = suspendCoroutine { done ->
    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { allowed, _ ->
        done.resume(allowed)
    }
}

/** Local notifications, kept by iOS until they show: no server, no push. The app has no others, so all are replaced. */
class IosNotifier(private val clock: Clock = ServerClock) : Notifier {
    /** A note about a new run: shown at once (no trigger), so nothing waits to be replaced. */
    override fun show(nudge: Nudge) {
        val content = UNMutableNotificationContent().apply {
            setTitle(nudge.title)
            setBody(nudge.text)
            nudge.page?.let { setUserInfo(mapOf<Any?, Any?>(PAGE to it.url)) }
            setSound(UNNotificationSound.defaultSound())
        }
        UNUserNotificationCenter.currentNotificationCenter()
            .addNotificationRequest(UNNotificationRequest.requestWithIdentifier("run-${nudge.id}", content, null), withCompletionHandler = null)
    }

    override fun replace(nudges: List<Nudge>) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removeAllPendingNotificationRequests()
        val now = clock.now()
        nudges.forEach { n ->
            val seconds = (n.at - now).inWholeSeconds
            if (seconds <= 0) return@forEach
            val content = UNMutableNotificationContent().apply {
                setTitle(n.title)
                setBody(n.text)
                n.page?.let { setUserInfo(mapOf<Any?, Any?>(PAGE to it.url)) }
                setSound(UNNotificationSound.defaultSound())
            }
            val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds.toDouble(), repeats = false)
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier("morning-${n.id}", content, trigger), withCompletionHandler = null)
        }
    }
}

/** Where a notification keeps the link a tap opens; iOSApp.swift reads it. */
private const val PAGE = "page"
