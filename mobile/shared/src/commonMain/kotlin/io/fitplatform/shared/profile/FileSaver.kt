package io.fitplatform.shared.profile

import androidx.compose.runtime.Composable
import io.fitplatform.domain.LocalFile

const val FILE_NOT_SAVED_MESSAGE = "The file could not be saved. Try again, or pick another place."

/**
 * Returns a function that asks where to keep a file this device has (Android: the system "save as", which offers
 * Downloads, Drive and the like; iOS: the Files export sheet) and puts it there. [onDone] gets whether it was saved,
 * and a message if saving failed; cancelling is not saved, without a message. The temporary file is removed either way.
 */
@Composable
expect fun rememberFileSaver(onDone: (saved: Boolean, error: String?) -> Unit): (LocalFile) -> Unit
