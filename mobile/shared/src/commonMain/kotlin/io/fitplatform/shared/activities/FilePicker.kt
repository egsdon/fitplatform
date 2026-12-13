package io.fitplatform.shared.activities

import androidx.compose.runtime.Composable

/** A file the user picked, read into memory. */
class PickedFile(val name: String, val bytes: ByteArray)

/** The server accepts uploads up to this size. */
const val MAX_UPLOAD_BYTES: Long = 100L * 1024 * 1024

const val FILE_TOO_LARGE_MESSAGE = "This file is larger than 100 MB. Split the export into smaller ZIPs and import them one by one."
const val FILE_UNREADABLE_MESSAGE = "The file could not be read."

/**
 * Returns a function that opens the system file picker (Android: Storage Access Framework; iOS: the Files
 * document picker). The chosen file is read off the main thread and passed to [onPicked]; problems such as
 * a file over [MAX_UPLOAD_BYTES] go to [onError]. Cancelling calls neither.
 */
@Composable
expect fun rememberFilePicker(onPicked: (PickedFile) -> Unit, onError: (String) -> Unit): () -> Unit
