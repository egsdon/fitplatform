package io.fitplatform.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import io.fitplatform.shared.record.Fix
import io.fitplatform.shared.record.Gps
import io.fitplatform.shared.record.RunNote

/** The phone's own GPS, a position a second. Needs no Google services. */
class AndroidGps(private val context: Context) : Gps {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var onFix: ((Fix) -> Unit)? = null
    private var listening = false
    private var held = false

    // An object, not a lambda: before Android 11 the system calls the other methods too, and they must be there.
    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            if (l.hasAccuracy() && l.accuracy < EXACT_M) manager.removeUpdates(roughly)
            if (l.hasAccuracy()) onFix?.invoke(Fix(l.elapsedRealtimeNanos / 1_000_000, l.latitude, l.longitude, l.accuracy.toDouble()))
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Called before Android 10")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private var onPlace: ((Pair<Double, Double>) -> Unit)? = null

    private val roughly = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            manager.removeUpdates(this)
            onPlace?.invoke(l.latitude to l.longitude)
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Called before Android 10")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    @SuppressLint("MissingPermission") // checked first
    override fun rough(onPlace: (Pair<Double, Double>) -> Unit) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        this.onPlace = onPlace
        manager.allProviders.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.elapsedRealtimeNanos }?.let { onPlace(it.latitude to it.longitude) }
        manager.removeUpdates(roughly)
        if (LocationManager.NETWORK_PROVIDER in manager.allProviders) manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0, 0f, roughly, Looper.getMainLooper())
    }

    override fun now(): Long = SystemClock.elapsedRealtime()

    @SuppressLint("MissingPermission") // checked first
    override fun start(onFix: (Fix) -> Unit): Boolean {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return false
        if (LocationManager.GPS_PROVIDER !in manager.allProviders) return false
        this.onFix = onFix
        if (!listening) manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, listener, Looper.getMainLooper())
        listening = true
        return true
    }

    override fun stop() {
        manager.removeUpdates(listener)
        manager.removeUpdates(roughly)
        listening = false
        onFix = null
    }

    override fun hold(note: RunNote) {
        if (held) {
            context.getSystemService(NotificationManager::class.java).notify(RECORD_NOTE, recordNote(context, note))
        } else {
            // Started from the page, with the app in front: Android allows it only then.
            context.startForegroundService(
                Intent(context, RecordService::class.java).putExtra(RecordService.TITLE, note.title).putExtra(RecordService.INDOOR, note.indoor).putExtra(RecordService.FROM, note.lock?.fromMs),
            )
            held = true
        }
    }

    override fun release() {
        if (held) context.stopService(Intent(context, RecordService::class.java))
        held = false
    }
}

/** Holds the app awake while a run is recorded, with the notification Android asks for. The recording is RunRecorder's. */
class RecordService : Service() {
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val from = intent?.extras?.getLong(FROM, NOT_YET)?.takeIf { it != NOT_YET }
        val note = recordNote(this, RunNote(intent?.getStringExtra(TITLE).orEmpty(), null, null, paused = false), from)
        val indoor = intent?.getBooleanExtra(INDOOR, false) == true
        when {
            // A treadmill run needs no place, and may be recorded where the phone doesn't allow one.
            indoor && Build.VERSION.SDK_INT >= 34 -> startForeground(RECORD_NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
            !indoor && Build.VERSION.SDK_INT >= 29 -> startForeground(RECORD_NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else -> startForeground(RECORD_NOTE, note)
        }
        if (awake == null) {
            awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fitplatform:record").apply { acquire(LONGEST_MS) }
        }
        // Not started again by itself: what was recorded waits in the app, paused.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        awake?.takeIf { it.isHeld }?.release()
        awake = null
        super.onDestroy()
    }

    companion object {
        const val TITLE = "title"
        const val INDOOR = "indoor"
        const val FROM = "from"
        private const val NOT_YET = -1L
        private const val LONGEST_MS = 24 * 60 * 60 * 1000L
    }
}

/** From here on the GPS alone is better. */
private const val EXACT_M = 25f
private const val RECORD_NOTE = 7001
private const val RECORD_CHANNEL = "recording"

/** On the lock screen too: how far and how fast, the next turn, and what is left of the route. */
private fun recordNote(context: Context, note: RunNote, /** When its clock began. */ from: Long? = note.lock?.fromMs): Notification {
    // Low: it is there to look at, without a sound.
    context.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(RECORD_CHANNEL, context.getString(R.string.record_channel), NotificationManager.IMPORTANCE_LOW))
    val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
        PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    return Notification.Builder(context, RECORD_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(ORANGE)
        .setContentTitle(note.title)
        .setContentText(note.text ?: context.getString(if (note.paused) R.string.record_paused else R.string.record_running))
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setContentIntent(open)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(Notification.CATEGORY_WORKOUT)
        .setSubText(note.left)
        .apply {
            if (from != null) setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - from)).setShowWhen(true).setUsesChronometer(true)
        }
        .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
        .build()
}
