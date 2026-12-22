package io.fitplatform.shared.profile

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.photo_no_camera
import io.fitplatform.shared.resources.photo_unreadable
import io.fitplatform.shared.uiText

val PHOTO_UNREADABLE: UiText = uiText(Res.string.photo_unreadable)
val PHOTO_NO_CAMERA: UiText = uiText(Res.string.photo_no_camera)

/** The longest side of a picked picture, in pixels: plenty to zoom into, little to hold in memory. */
const val PICKED_MAX_SIDE = 1600

class PhotoPicker(
    val fromGallery: () -> Unit,
    /** Null on a device without a camera. */
    val fromCamera: (() -> Unit)?,
)

/**
 * The phone's own gallery and camera. Neither needs a permission from Android; iOS asks once for the camera. The
 * picture arrives upright, at most [PICKED_MAX_SIDE] a side. Cancelling calls neither function.
 */
@Composable
expect fun rememberPhotoPicker(onPicked: (ImageBitmap) -> Unit, onError: (UiText) -> Unit): PhotoPicker

/** Null if this picture can't be written as one. */
expect fun ImageBitmap.toJpeg(quality: Int = 88): ByteArray?
