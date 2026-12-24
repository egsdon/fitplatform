package io.fitplatform.android

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.widget.HomeWidgets
import io.fitplatform.shared.widget.TodayCard
import io.fitplatform.shared.widget.TodayWidget
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.koin.core.context.GlobalContext

/**
 * The home screen widget: today's workout, large, the week's running so far, and the crooked sign of a street that is about to go. Drawn from what the app saved
 * on the phone, so it needs no connection; drawn again when the app reads the calendar, after midnight, and when
 * the phone asks (a restart, a new widget).
 */
class TodayWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == MIDNIGHT) onUpdate(context, AppWidgetManager.getInstance(context), ids(context)) else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val card = try {
                    withTimeout(8_000) { GlobalContext.get().get<TodayWidget>().card() }
                } catch (e: CancellationException) {
                    null
                } catch (e: Exception) {
                    null
                }
                manager.updateAppWidget(appWidgetIds, views(context, card))
                nextMidnight(context)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(midnight(context))
    }

    private fun views(context: Context, card: TodayCard?): RemoteViews = RemoteViews(context.packageName, R.layout.widget_today).apply {
        // Unread (it shouldn't happen): the layout's own words, which say to open the app.
        if (card != null) {
            setTextViewText(R.id.widget_heading, card.heading)
            setTextViewText(R.id.widget_title, card.title)
            setTextViewText(R.id.widget_sign, card.sign.orEmpty())
            setContentDescription(R.id.widget_sign, card.signSpoken)
            setViewVisibility(R.id.widget_sign, if (card.sign == null) View.GONE else View.VISIBLE)
            setTextViewText(R.id.widget_line, card.line.orEmpty())
            setViewVisibility(R.id.widget_line, if (card.line == null) View.GONE else View.VISIBLE)
            // The gap after the number is in the text: before the week's first run there is no number.
            setTextViewText(R.id.widget_week, card.week?.let { "$it  " }.orEmpty())
            setTextViewText(R.id.widget_week_note, card.weekNote.orEmpty())
            setViewVisibility(R.id.widget_week_row, if (card.week == null && card.weekNote == null) View.GONE else View.VISIBLE)
            val progress = card.progress
            setViewVisibility(R.id.widget_progress, if (progress == null) View.GONE else View.VISIBLE)
            if (progress != null) setProgressBar(R.id.widget_progress, STEPS, (progress * STEPS).toInt(), false)
        }
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
    }

    /** Just after midnight "today" is another day. Not exact, and not waking the phone: it's drawn when next seen. */
    private fun nextMidnight(context: Context) {
        val zone = ZoneId.systemDefault()
        val today = java.time.Instant.ofEpochMilli(ServerClock.now().toEpochMilliseconds()).atZone(zone).toLocalDate()
        val midnight = today.plusDays(1).atStartOfDay(zone).plusMinutes(1).toInstant().toEpochMilli()
        val at = ServerClock.phoneTime(Instant.fromEpochMilliseconds(midnight)).toEpochMilliseconds()
        context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, at, midnight(context))
    }

    private fun midnight(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, TodayWidgetProvider::class.java).setAction(MIDNIGHT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val MIDNIGHT = "io.fitplatform.widget.MIDNIGHT"
        private const val STEPS = 1000

        fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
    }
}

/** Asks the widgets on the home screen, if any, to draw themselves again. */
class AndroidHomeWidgets(private val context: Context) : HomeWidgets {
    override fun update() {
        val ids = TodayWidgetProvider.ids(context)
        if (ids.isEmpty()) return
        context.sendBroadcast(
            Intent(context, TodayWidgetProvider::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
        )
    }
}
