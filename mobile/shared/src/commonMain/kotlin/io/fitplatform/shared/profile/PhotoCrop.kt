package io.fitplatform.shared.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.photo_crop_hint
import io.fitplatform.shared.resources.photo_crop_title
import io.fitplatform.shared.resources.photo_use
import io.fitplatform.shared.resources.profile_photo
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.ui.fullScreenDialog
import kotlin.math.min
import org.jetbrains.compose.resources.stringResource

/** The square kept of a [width] × [height] picture: its middle, and how far in it is zoomed. Never past an edge. */
internal data class Crop(val width: Int, val height: Int, val x: Float = width / 2f, val y: Float = height / 2f, val zoom: Float = 1f) {
    /** Its side in the picture's pixels. */
    val side: Float get() = min(width, height) / zoom
    val left: Float get() = x - side / 2
    val top: Float get() = y - side / 2

    /** After a drag of [pan] and a pinch of [by] on a square of [box] screen pixels: the picture follows the finger. */
    fun moved(pan: Offset, by: Float, box: Float): Crop {
        val zoomed = copy(zoom = (zoom * by).coerceIn(1f, MAX_ZOOM))
        val perPixel = zoomed.side / box
        val half = zoomed.side / 2
        return zoomed.copy(
            x = (x - pan.x * perPixel).coerceIn(half, maxOf(half, width - half)),
            y = (y - pan.y * perPixel).coerceIn(half, maxOf(half, height - half)),
        )
    }

    private companion object {
        const val MAX_ZOOM = 5f
    }
}

/** The kept square of [picture] as a JPEG of [PHOTO_SIDE] pixels a side. */
internal fun cropped(picture: ImageBitmap, crop: Crop): ByteArray? {
    val out = ImageBitmap(PHOTO_SIDE, PHOTO_SIDE)
    Canvas(out).drawImageRect(
        picture,
        srcOffset = IntOffset(crop.left.toInt().coerceAtLeast(0), crop.top.toInt().coerceAtLeast(0)),
        srcSize = IntSize(crop.side.toInt(), crop.side.toInt()),
        dstSize = IntSize(PHOTO_SIDE, PHOTO_SIDE),
        paint = Paint().apply { filterQuality = FilterQuality.High },
    )
    return out.toJpeg()
}

private const val PHOTO_SIDE = 640

/** The picked picture behind a circle: drag and pinch until it sits right. */
@Composable
internal fun PhotoCropDialog(picture: ImageBitmap, onUse: (Crop) -> Unit, onCancel: () -> Unit) {
    var crop by remember(picture) { mutableStateOf(Crop(picture.width, picture.height)) }
    Dialog(onCancel, fullScreenDialog()) {
        Surface(Modifier.fillMaxSize(), color = FitColors.Ground, contentColor = FitColors.White) {
            Column(Modifier.safeDrawingPadding().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.photo_crop_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(Res.string.photo_crop_hint), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val name = stringResource(Res.string.profile_photo)
                    Canvas(
                        Modifier.widthIn(max = 480.dp).aspectRatio(1f, matchHeightConstraintsFirst = false).clipToBounds()
                            .semantics { contentDescription = name }
                            .pointerInput(picture) { detectTransformGestures { _, pan, by, _ -> crop = crop.moved(pan, by, size.width.toFloat()) } },
                    ) {
                        val scale = size.width / crop.side
                        withTransform({
                            translate(-crop.left * scale, -crop.top * scale)
                            scale(scale, scale, Offset.Zero)
                        }) { drawImage(picture, filterQuality = FilterQuality.Medium) }
                        val outside = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(Offset.Zero, Size(size.width, size.height)))
                            addOval(Rect(Offset.Zero, Size(size.width, size.height)))
                        }
                        drawPath(outside, FitColors.Ground.copy(alpha = 0.72f))
                        drawCircle(FitColors.White, size.width / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitPrimaryButton(stringResource(Res.string.photo_use), { onUse(crop) }, Modifier.weight(1f).testTag(TestTags.PHOTO_USE))
                    FitSecondaryButton(stringResource(Res.string.action_cancel), onCancel)
                }
            }
        }
    }
}
