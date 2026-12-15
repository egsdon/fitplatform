package io.fitplatform.shared.activities

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import io.fitplatform.shared.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit, onError: (UiText) -> Unit): () -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val failed by rememberUpdatedState(onError)
    // Storage Access Framework: no storage permission needed, works with Drive, Downloads, USB, etc.
    // FIT files have no registered MIME type, so allow any file; the server checks the content.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { read(context, uri) } }
            result.fold(
                onSuccess = { file -> if (file == null) failed(FILE_TOO_LARGE) else picked(file) },
                onFailure = { failed(FILE_UNREADABLE) },
            )
        }
    }
    return { launcher.launch(arrayOf("*/*")) }
}

/** Reads the document, or returns null if it is over [MAX_UPLOAD_BYTES]. */
private fun read(context: Context, uri: Uri): PickedFile? {
    var name = "upload"
    var size = -1L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { name = c.getString(it) }
            c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
        }
    }
    if (size > MAX_UPLOAD_BYTES) return null
    val input = context.contentResolver.openInputStream(uri) ?: error("no stream")
    val out = ByteArrayOutputStream(if (size in 1..MAX_UPLOAD_BYTES) size.toInt() else 64 * 1024)
    input.use {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = it.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_UPLOAD_BYTES) return null // some providers don't report a size
            out.write(buffer, 0, n)
        }
    }
    return PickedFile(name, out.toByteArray())
}
