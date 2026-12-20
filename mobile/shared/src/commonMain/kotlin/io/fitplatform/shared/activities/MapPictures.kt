package io.fitplatform.shared.activities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.fitplatform.designsystem.LocalPageMoving
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.map.MapSnapshotter
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position
import kotlin.time.Duration.Companion.seconds

/**
 * Still pictures of the map, for pages that scroll: a live map there would be a second thing to scroll, and costs a
 * weak phone more than the page itself. The last ones stay in memory; the map keeps its tiles on disk, so a street seen
 * before shows offline too.
 */
internal object MapPictures {
    private data class Key(val frame: MapFrame, val density: Float)

    /** Oldest use first. */
    private val kept = LinkedHashMap<Key, ImageBitmap>()
    private val one = Mutex()
    private var snapshotter: MapSnapshotter? = null

    fun kept(frame: MapFrame, density: Density): ImageBitmap? {
        val key = Key(frame, density.density)
        return kept.remove(key)?.also { kept[key] = it }
    }

    /**
     * The picture of [frame], or null when the map can't be had now. One at a time, and each once [rest] returns: it is
     * the phone's work to draw it, partly on the thread that scrolls.
     */
    suspend fun load(frame: MapFrame, density: Density, rest: suspend () -> Unit): ImageBitmap? = one.withLock {
        kept(frame, density)?.let { return it }
        rest()
        try {
            val from = snapshotter ?: DefaultMapRuntime.instance.createSnapshotter(BaseStyle.Json(MapStyle.PLAIN)).also { snapshotter = it }
            val picture = withTimeout(PATIENCE) {
                from.capture(frame.size) {
                    cameraPosition = CameraPosition(center = Position(longitude = frame.longitude, latitude = frame.latitude), zoom = frame.zoom)
                    this.density = density
                }
            }
            kept[Key(frame, density.density)] = picture
            var held = kept.values.sumOf { it.width.toLong() * it.height }
            while (held > MAX_PIXELS && kept.size > 1) {
                val oldest = kept.keys.first()
                held -= kept.remove(oldest)!!.let { it.width.toLong() * it.height }
            }
            picture
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            startOver()
        } catch (_: Exception) {
            startOver()
        }
    }

    /** A snapshotter that failed, for want of a connection for one, is not asked again. */
    private fun startOver(): ImageBitmap? {
        snapshotter?.close()
        snapshotter = null
        return null
    }

    private val PATIENCE = 20.seconds

    /** Some 32 MB at 4 bytes each: the maps of several screens. */
    private const val MAX_PIXELS = 8_000_000L
}

/** The picture of [frame] once there is one; tried again, ever less often, while it can't be had. */
@Composable
internal fun rememberMapPicture(frame: MapFrame): ImageBitmap? {
    val density = LocalDensity.current
    val moving = LocalPageMoving.current
    var picture by remember(frame, density) { mutableStateOf(MapPictures.kept(frame, density)) }
    LaunchedEffect(frame, density) {
        var wait = 4
        while (picture == null) {
            picture = MapPictures.load(frame, density, rest = { snapshotFlow(moving).first { !it } })
            if (picture == null) delay(wait.seconds)
            wait = minOf(wait * 2, 60)
        }
    }
    return picture
}
