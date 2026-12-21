package io.fitplatform.shared.activities

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import io.fitplatform.shared.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun rememberPictureSharer(onError: (UiText) -> Unit): (picture: ImageBitmap, name: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val error by rememberUpdatedState(onError)
    return remember(context) {
        { picture, name ->
            scope.launch {
                val uri = withContext(Dispatchers.IO) { runCatching { save(context, picture, name) }.getOrNull() }
                if (uri == null) {
                    error(PICTURE_NOT_SHARED)
                    return@launch
                }
                val send = Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // The app that gets it may only read it: the grant goes with the clip.
                send.clipData = ClipData.newRawUri(name, uri)
                val chooser = Intent.createChooser(send, null)
                if (context.activity() == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(chooser) }.onFailure { error(PICTURE_NOT_SHARED) }
            }
        }
    }
}

/**
 * Writes the picture as a PNG in the app's cache, where the FileProvider declared in the app's manifest
 * (`<applicationId>.pictures`) lets the app it is sent to read it. Only the last one is kept.
 */
private fun save(context: Context, picture: ImageBitmap, name: String): android.net.Uri {
    val dir = File(context.cacheDir, "pictures").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, "$name.png")
    var bitmap = picture.asAndroidBitmap()
    // A picture drawn by the GPU can't be read back to compress; a copy in memory can.
    if (bitmap.config == Bitmap.Config.HARDWARE) bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    return FileProvider.getUriForFile(context, context.packageName + ".pictures", file)
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
