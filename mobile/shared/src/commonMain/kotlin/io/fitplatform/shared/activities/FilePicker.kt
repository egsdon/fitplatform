package io.fitplatform.shared.activities

import androidx.compose.runtime.Composable
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.import_too_large
import io.fitplatform.shared.resources.import_unreadable
import io.fitplatform.shared.uiText

/** A file the user picked, read into memory. */
class PickedFile(val name: String, val bytes: ByteArray)

/** The server accepts uploads up to this size. */
const val MAX_UPLOAD_BYTES: Long = 100L * 1024 * 1024

val FILE_TOO_LARGE: UiText = uiText(Res.string.import_too_large)
val FILE_UNREADABLE: UiText = uiText(Res.string.import_unreadable)

/**
 * Returns a function that opens the system file picker (Android: Storage Access Framework; iOS: the Files
 * document picker). The chosen file is read off the main thread and passed to [onPicked]; problems such as
 * a file over [MAX_UPLOAD_BYTES] go to [onError]. Cancelling calls neither.
 */
@Composable
expect fun rememberFilePicker(onPicked: (PickedFile) -> Unit, onError: (UiText) -> Unit): () -> Unit
