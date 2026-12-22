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
                val file = withContext(Dispatchers.IO) { runCatching { save(context, picture, name) }.getOrNull() }
                if (file == null || !context.send(file, "image/png")) error(PICTURE_NOT_SHARED)
            }
        }
    }
}

/** Opens the system's chooser with [file], one of [sharedFile]'s. False when it can't be opened. */
internal fun Context.send(file: File, type: String): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(this, "$packageName.pictures", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(type)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The app that gets it may only read it: the grant goes with the clip.
    send.clipData = ClipData.newRawUri(file.name, uri)
    val chooser = Intent.createChooser(send, null)
    if (activity() == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(chooser)
}.isSuccess

/**
 * An empty place for a file to share in the app's cache, where the FileProvider declared in the app's manifest
 * (`<applicationId>.pictures`) lets the app it is sent to read it. Only the last one is kept.
 */
internal fun sharedFile(context: Context, name: String): File {
    val dir = File(context.cacheDir, "pictures").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    return File(dir, name)
}

private fun save(context: Context, picture: ImageBitmap, name: String): File {
    val file = sharedFile(context, "$name.png")
    var bitmap = picture.asAndroidBitmap()
    // A picture drawn by the GPU can't be read back to compress; a copy in memory can.
    if (bitmap.config == Bitmap.Config.HARDWARE) bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    return file
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
