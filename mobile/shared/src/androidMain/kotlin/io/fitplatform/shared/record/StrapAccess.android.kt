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

/** Before Android 12 looking for a strap needs the location, which the page asks for anyway. */
private val STRAP_PERMISSIONS =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

@Composable
actual fun rememberStrapAccess(onResult: (Boolean) -> Unit): StrapAccess {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onResult)
    fun allowed() = STRAP_PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { latest(allowed()) }
    return remember(launcher, context) { StrapAccess { if (allowed()) latest(true) else launcher.launch(STRAP_PERMISSIONS) } }
}
