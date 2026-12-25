package io.fitplatform.shared.friends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.unit.Dp
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PeopleRepository
import io.fitplatform.shared.profile.Avatar
import io.fitplatform.shared.profile.ownPhoto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** Others' pictures, unpacked for the screen; the last ones stay in memory. A new picture has a new tag. */
class PeoplePhotos(private val people: PeopleRepository, private val work: CoroutineDispatcher = Dispatchers.Default) {
    /** Oldest use first. Read and written on the main thread only. */
    private val kept = LinkedHashMap<String, ImageBitmap>()
    private val one = Mutex()

    fun kept(tag: String): ImageBitmap? = kept.remove(tag)?.also { kept[tag] = it }

    /** Null when it can't be had now. */
    suspend fun load(id: String, tag: String): ImageBitmap? = one.withLock {
        kept(tag)?.let { return it }
        val jpeg = (people.photo(id) as? Outcome.Success)?.value ?: return null
        val picture = withContext(work) { runCatching { jpeg.decodeToImageBitmap() }.getOrNull() } ?: return null
        kept[tag] = picture
        while (kept.size > MOST) kept.remove(kept.keys.first())
        picture
    }

    fun forget() = kept.clear()

    private companion object {
        const val MOST = 60
    }
}

/** Someone's picture by its [tag]; null while it isn't here, or without one. */
@Composable
internal fun personPhoto(id: String, tag: String?): ImageBitmap? {
    if (tag == null) return null
    val photos = koinInject<PeoplePhotos>()
    var picture by remember(tag) { mutableStateOf(photos.kept(tag)) }
    LaunchedEffect(tag) { if (picture == null) picture = photos.load(id, tag) }
    return picture
}

/** Someone's picture, or their initials. [you] see your own as this phone has it, also when others don't. */
@Composable
internal fun PersonAvatar(id: String, name: String, tag: String?, size: Dp, modifier: Modifier = Modifier, you: Boolean = false) =
    Avatar(name, if (you) ownPhoto() else personPhoto(id, tag), size, modifier)
