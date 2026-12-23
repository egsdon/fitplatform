package io.fitplatform.shared.record

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/** Asks for notifications in the same go: the one shown during a run is how Android says the app is still at work. */
@Composable
actual fun rememberLocationAccess(onResult: (Boolean) -> Unit): LocationAccess {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onResult)
    fun allowed() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { latest(allowed()) }
    return remember(launcher, context) {
        LocationAccess(::allowed) {
            val location = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            launcher.launch(if (Build.VERSION.SDK_INT < 33) location else location + Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
