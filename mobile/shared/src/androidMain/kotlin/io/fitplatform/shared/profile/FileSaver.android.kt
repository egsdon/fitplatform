package io.fitplatform.shared.profile

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.fitplatform.domain.LocalFile
import io.fitplatform.shared.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun rememberFileSaver(onDone: (saved: Boolean, error: UiText?) -> Unit): (LocalFile) -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    // The picker may outlive this activity (rotation, low memory): keep which file it is for.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    // Storage Access Framework: no storage permission, and the user picks the place (Downloads, Drive, USB...).
    val launcher = rememberLauncherForActivityResult(SaveAs()) { uri ->
        val path = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (uri == null) {
            File(path).delete()
            done(false, null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { copy(context, File(path), uri) } }
            File(path).delete()
            done(result.isSuccess, if (result.isSuccess) null else FILE_NOT_SAVED_MESSAGE)
        }
    }
    return { file ->
        pending = file.path
        launcher.launch(file)
    }
}

/** The system's "save as" for a file of any type. With the wrong type Android adds that type's extension to the name. */
private class SaveAs : ActivityResultContract<LocalFile, Uri?>() {
    override fun createIntent(context: Context, input: LocalFile): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.mimeType).putExtra(Intent.EXTRA_TITLE, input.name)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.takeIf { resultCode == Activity.RESULT_OK }?.data
}

private fun copy(context: Context, from: File, to: Uri) {
    val out = context.contentResolver.openOutputStream(to) ?: error("no stream")
    out.use { sink -> from.inputStream().use { it.copyTo(sink, 64 * 1024) } }
}
