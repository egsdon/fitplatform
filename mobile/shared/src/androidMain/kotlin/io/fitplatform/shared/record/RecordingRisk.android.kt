package io.fitplatform.shared.record

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_background
import io.fitplatform.shared.resources.record_background_open
import io.fitplatform.shared.resources.record_saver
import io.fitplatform.shared.resources.record_saver_open

@Composable
actual fun rememberRecordingRisk(): RecordingRisk? {
    val context = LocalContext.current
    var risk by remember { mutableStateOf<RecordingRisk?>(null) }
    LifecycleResumeEffect(context) {
        risk = riskOn(context)
        onPauseOrDispose { }
    }
    return risk
}

private fun riskOn(context: Context): RecordingRisk? {
    fun open(intent: Intent) = try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
    return when {
        Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java).isBackgroundRestricted ->
            RecordingRisk(Res.string.record_background, Res.string.record_background_open) { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
        context.getSystemService(PowerManager::class.java).isPowerSaveMode ->
            RecordingRisk(Res.string.record_saver, Res.string.record_saver_open) { open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
        else -> null
    }
}
