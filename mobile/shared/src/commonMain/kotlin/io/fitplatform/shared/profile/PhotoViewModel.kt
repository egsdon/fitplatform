package io.fitplatform.shared.profile

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PhotoRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

data class PhotoState(
    val photo: ImageBitmap? = null,
    /** Just picked, being placed in its circle. */
    val cropping: ImageBitmap? = null,
    val saving: Boolean = false,
    val error: UiText? = null,
)

/** Your picture, wherever it is shown, and changing it. */
class PhotoViewModel(
    private val photos: PhotoRepository,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val decode: (ByteArray) -> ImageBitmap? = { runCatching { it.decodeToImageBitmap() }.getOrNull() },
) : ViewModel() {
    private val _state = MutableStateFlow(PhotoState())
    val state: StateFlow<PhotoState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            photos.observe().collect { jpeg ->
                val photo = jpeg?.let { withContext(work) { decode(it) } }
                _state.update { it.copy(photo = photo) }
            }
        }
    }

    /** Quietly: without a connection the picture kept on this phone stays. */
    fun refresh() {
        viewModelScope.launch { photos.refresh() }
    }

    fun picked(picture: ImageBitmap) = _state.update { it.copy(cropping = picture, error = null) }

    fun cancelCrop() = _state.update { it.copy(cropping = null) }

    fun failed(error: UiText) = _state.update { it.copy(cropping = null, error = error) }

    /** [make] draws the chosen circle as a JPEG; null when that failed. */
    fun use(make: () -> ByteArray?) {
        if (_state.value.saving) return
        _state.update { it.copy(cropping = null, saving = true, error = null) }
        viewModelScope.launch {
            val jpeg = withContext(work) { runCatching(make).getOrNull() }
            finish(if (jpeg == null) PHOTO_UNREADABLE else (photos.set(jpeg) as? Outcome.Failure)?.let { UiText.Plain(it.error.userMessage()) })
        }
    }

    fun remove() {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch { finish((photos.remove() as? Outcome.Failure)?.let { UiText.Plain(it.error.userMessage()) }) }
    }

    private fun finish(error: UiText?) = _state.update { it.copy(saving = false, error = error) }
}
