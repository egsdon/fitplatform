package io.fitplatform.shared.activities

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.fitplatform.designsystem.MapColors
import io.fitplatform.domain.ActivityStoryRepository
import io.fitplatform.shared.profile.toJpeg
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.run_photo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Your photos of runs, unpacked for the screen; the last few stay in memory. */
class RunPhotos(private val story: ActivityStoryRepository, private val work: CoroutineDispatcher = Dispatchers.Default) {
    /** Oldest use first. Read and written on the main thread only. */
    private val kept = LinkedHashMap<String, ImageBitmap>()
    private val one = Mutex()

    fun kept(photo: String): ImageBitmap? = kept.remove(photo)?.also { kept[photo] = it }

    /** Null when it can't be had now. */
    suspend fun load(activityId: String, photo: String): ImageBitmap? = one.withLock {
        kept(photo)?.let { return it }
        val jpeg = story.photo(activityId, photo) ?: return null
        val picture = withContext(work) { runCatching { jpeg.decodeToImageBitmap() }.getOrNull() } ?: return null
        kept[photo] = picture
        var held = kept.values.sumOf { it.width.toLong() * it.height }
        while (held > MAX_PIXELS && kept.size > 1) held -= kept.remove(kept.keys.first())!!.let { it.width.toLong() * it.height }
        picture
    }

    fun forget() = kept.clear()

    private companion object {
        /** Some 40 MB at 4 bytes each. */
        const val MAX_PIXELS = 10_000_000L
    }
}

/** One photo of a run, filling its place; plain ground until it is here. */
@Composable
internal fun RunPhoto(activityId: String, photo: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val photos = koinInject<RunPhotos>()
    var picture by remember(photo) { mutableStateOf(photos.kept(photo)) }
    LaunchedEffect(photo) { if (picture == null) picture = photos.load(activityId, photo) }
    Box(modifier.background(MapColors.Block)) {
        picture?.let { Image(it, stringResource(Res.string.run_photo), Modifier.fillMaxSize(), contentScale = scale) }
    }
}

/** A picked picture as it is sent: at most [SENT_MAX_SIDE] a side and [SENT_MAX_BYTES], without what the camera wrote into it (where it was, say). */
internal fun ImageBitmap.toSend(): ByteArray? {
    val small = scaledTo(sentSize(width, height))
    return listOf(85, 72, 58, 40).firstNotNullOfOrNull { quality -> small.toJpeg(quality)?.takeIf { it.size <= SENT_MAX_BYTES } }
}

internal fun sentSize(width: Int, height: Int): IntSize {
    val shrink = minOf(1f, SENT_MAX_SIDE.toFloat() / maxOf(width, height))
    return IntSize((width * shrink).toInt().coerceAtLeast(1), (height * shrink).toInt().coerceAtLeast(1))
}

private fun ImageBitmap.scaledTo(size: IntSize): ImageBitmap {
    if (size.width == width && size.height == height) return this
    val out = ImageBitmap(size.width, size.height)
    Canvas(out).drawImageRect(this, IntOffset.Zero, IntSize(width, height), IntOffset.Zero, size, Paint().apply { filterQuality = FilterQuality.High })
    return out
}

private const val SENT_MAX_SIDE = 1280
private const val SENT_MAX_BYTES = 1024 * 1024
