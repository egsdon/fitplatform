package io.fitplatform.shared.profile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import io.fitplatform.shared.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

@Composable
actual fun rememberPhotoPicker(onPicked: (ImageBitmap) -> Unit, onError: (UiText) -> Unit): PhotoPicker {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val failed by rememberUpdatedState(onError)
    fun open(uri: Uri, then: () -> Unit = {}) {
        scope.launch {
            val picture = withContext(Dispatchers.IO) { runCatching { read(context, uri) }.getOrNull().also { then() } }
            if (picture == null) failed(PHOTO_UNREADABLE) else picked(picture.asImageBitmap())
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) open(uri) }
    // The camera app writes into this file. Its name is fixed, so it is found again if Android closed the app meanwhile.
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = shot(context)
        if (taken) open(Uri.fromFile(file)) { file.delete() } else file.delete()
    }
    return remember(context, gallery, camera) {
        PhotoPicker(
            fromGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            fromCamera = if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                {
                    try {
                        camera.launch(FileProvider.getUriForFile(context, context.packageName + ".pictures", shot(context)))
                    } catch (_: ActivityNotFoundException) {
                        failed(PHOTO_NO_CAMERA)
                    }
                }
            } else {
                null
            },
        )
    }
}

/** In the folder the FileProvider shares: see shared_pictures.xml. */
private fun shot(context: Context) = File(File(context.cacheDir, "pictures").apply { mkdirs() }, "profile.jpg")

private fun read(context: Context, uri: Uri): Bitmap =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(context, uri) else decodeBefore28(context, uri)

/** Upright by itself: it follows the direction the picture says it was taken in. */
@RequiresApi(Build.VERSION_CODES.P)
private fun decode(context: Context, uri: Uri): Bitmap {
    val source = if (uri.scheme == "file") ImageDecoder.createSource(File(uri.path!!)) else ImageDecoder.createSource(context.contentResolver, uri)
    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        // In memory, not on the GPU: it is drawn again when it is cropped.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val shrink = PICKED_MAX_SIDE.toFloat() / max(info.size.width, info.size.height)
        if (shrink < 1) decoder.setTargetSize((info.size.width * shrink).toInt().coerceAtLeast(1), (info.size.height * shrink).toInt().coerceAtLeast(1))
    }
}

private fun decodeBefore28(context: Context, uri: Uri): Bitmap {
    fun <T> stream(read: (java.io.InputStream) -> T): T = (context.contentResolver.openInputStream(uri) ?: error("no stream")).use(read)
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream { BitmapFactory.decodeStream(it, null, size) }
    var sample = 1
    while (max(size.outWidth, size.outHeight) / sample > PICKED_MAX_SIDE) sample *= 2
    val bitmap = stream { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: error("not a picture")
    val degrees = when (stream { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
}

actual fun ImageBitmap.toJpeg(quality: Int): ByteArray? =
    ByteArrayOutputStream().takeIf { asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, quality, it) }?.toByteArray()
