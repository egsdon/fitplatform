package io.fitplatform.android

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.AppPage
import io.fitplatform.shared.reminders.Notifier
import io.fitplatform.shared.reminders.Nudge
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The morning reminder on Android: an alarm a day, which wakes [ReminderReceiver] to show the notification. Not exact
 * (no special permission needed): Android may let it come a few minutes late. Alarms don't survive a restart of the
 * phone, so what is scheduled is also saved, and set again when the phone starts.
 */
class AndroidNotifier(private val context: Context, private val clock: Clock = ServerClock) : Notifier {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun replace(nudges: List<Nudge>) {
        prefs.getStringSet(SAVED, emptySet()).orEmpty().mapNotNull(::parse).forEach { alarms.cancel(pending(it)) }
        val now = clock.now()
        val ahead = nudges.filter { it.at > now }
        ahead.forEach(::schedule)
        prefs.edit().putStringSet(SAVED, ahead.map(::line).toSet()).apply()
    }

    /** After a restart, or another time set on the phone: the saved ones still to come. */
    fun again() {
        val now = clock.now()
        prefs.getStringSet(SAVED, emptySet()).orEmpty().mapNotNull(::parse).filter { it.at > now }.forEach(::schedule)
    }

    /** A note about a new run, on its own channel: it can be turned off apart from the reminders. */
    override fun show(nudge: Nudge) = post(context, RUNS_CHANNEL, context.getString(R.string.runs_channel), nudge.id, nudge.title, nudge.text, nudge.page?.url)

    private fun schedule(n: Nudge) = alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ServerClock.phoneTime(n.at).toEpochMilliseconds(), pending(n))

    private fun pending(n: Nudge): PendingIntent = PendingIntent.getBroadcast(
        context, n.id,
        Intent(context, ReminderReceiver::class.java).putExtra(TITLE, n.title).putExtra(TEXT, n.text).putExtra(ID, n.id).putExtra(PAGE, n.page?.url),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val PREFS = "fitplatform_reminders"
        private const val SAVED = "scheduled"
        internal const val TITLE = "title"
        internal const val TEXT = "text"
        internal const val ID = "id"
        internal const val PAGE = "page"

        // One line a nudge: id, time, title, text and page, split by a character neither can hold.
        private const val SEP = '\u001F'

        internal fun line(n: Nudge) = listOf(n.id, n.at.toEpochMilliseconds(), n.title, n.text, n.page?.url.orEmpty()).joinToString("$SEP")

        internal fun parse(line: String): Nudge? {
            val p = line.split(SEP)
            if (p.size !in 4..5) return null
            val id = p[0].toIntOrNull() ?: return null
            val at = p[1].toLongOrNull()?.let(Instant::fromEpochMilliseconds) ?: return null
            return Nudge(id, at, p[2], p[3], p.getOrNull(4)?.let(AppPage::of))
        }
    }
}

/** Shows the day's reminder; tapping it opens what it is about. Also sets the reminders again after the phone restarts or its clock is set. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> AndroidNotifier(context).again()
            Intent.ACTION_TIME_CHANGED -> {
                ServerClock.forget()
                AndroidNotifier(context).again()
                AndroidHomeWidgets(context).update()
            }
            else -> show(context, intent)
        }
    }

    private fun show(context: Context, intent: Intent) = post(
        context, REMINDER_CHANNEL, context.getString(R.string.reminder_channel),
        intent.getIntExtra(AndroidNotifier.ID, 0), intent.getStringExtra(AndroidNotifier.TITLE), intent.getStringExtra(AndroidNotifier.TEXT), intent.getStringExtra(AndroidNotifier.PAGE),
    )
}

// The channel keeps its first id: phones that had the morning reminder keep their setting for it.
private const val REMINDER_CHANNEL = "morning_reminder"
private const val RUNS_CHANNEL = "runs"
internal const val ORANGE = 0xFFFF8A4F.toInt()

/** Shows a notification now; tapping it opens [page], a link of the app's, or Home. Nothing when notifications are off for the app. */
private fun post(context: Context, channel: String, channelName: String, id: Int, title: String?, text: String?, page: String?) {
    val manager = context.getSystemService(NotificationManager::class.java)
    if (!manager.areNotificationsEnabled()) return
    manager.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT))
    val intent = if (page == null) context.packageManager.getLaunchIntentForPackage(context.packageName)
    else Intent(Intent.ACTION_VIEW, Uri.parse(page), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val open = intent?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
    val notification = android.app.Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(ORANGE)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(android.app.Notification.BigTextStyle().bigText(text))
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    manager.notify(id, notification)
}
