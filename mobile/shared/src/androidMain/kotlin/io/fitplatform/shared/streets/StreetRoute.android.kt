package io.fitplatform.shared.streets

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import io.fitplatform.shared.activities.send
import io.fitplatform.shared.activities.sharedFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
actual fun rememberGpxSharer(): GpxSharer {
    val context = LocalContext.current
    return remember(context) {
        GpxSharer { name, gpx ->
            val file = withContext(Dispatchers.IO) {
                try {
                    sharedFile(context, "$name.gpx").apply { writeText(gpx) }
                } catch (_: IOException) {
                    null
                }
            }
            file != null && (context.openInGarminConnect(file) || context.send(file, GPX))
        }
    }
}

/** Garmin's app takes a GPX file that is opened with it. Which kind of file it says it takes has changed over the years. */
private fun Context.openInGarminConnect(file: File): Boolean {
    val uri = FileProvider.getUriForFile(this, "$packageName.pictures", file)
    for (type in listOf(GPX, "application/octet-stream", "application/xml", "text/xml")) {
        val open = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).setPackage("com.garmin.android.apps.connectmobile")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        open.clipData = ClipData.newRawUri(file.name, uri)
        try {
            startActivity(open)
            return true
        } catch (_: ActivityNotFoundException) {
            // Not this kind, or no Garmin Connect here.
        } catch (_: SecurityException) {
            return false
        }
    }
    return false
}

private const val GPX = "application/gpx+xml"
