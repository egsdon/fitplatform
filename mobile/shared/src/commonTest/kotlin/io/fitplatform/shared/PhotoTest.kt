package io.fitplatform.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PhotoRepository
import io.fitplatform.shared.profile.Crop
import io.fitplatform.shared.profile.PHOTO_UNREADABLE
import io.fitplatform.shared.profile.PhotoViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aCropStartsAsTheMiddleSquareAndFollowsTheFinger() {
        val wide = Crop(1600, 900)
        assertEquals(900f, wide.side)
        assertEquals(350f, wide.left)
        // 90 screen pixels of 900 is a tenth of the square: dragging right shows more of the left.
        assertEquals(260f, wide.moved(Offset(90f, 0f), 1f, 900f).left)
    }

    @Test
    fun aCropNeverLeavesThePicture() {
        val wide = Crop(1600, 900)
        assertEquals(0f, wide.moved(Offset(5000f, 5000f), 1f, 900f).left)
        assertEquals(700f, wide.moved(Offset(-5000f, 0f), 1f, 900f).left)
        assertEquals(0f, wide.moved(Offset(0f, 300f), 1f, 900f).top, "no room to move up or down before zooming in")

        val near = wide.moved(Offset.Zero, 100f, 900f)
        assertEquals(180f, near.side, "five times at most")
        val corner = near.moved(Offset(-9000f, -9000f), 1f, 900f)
        assertEquals(1600f, corner.left + corner.side)
        assertEquals(900f, corner.top + corner.side)
        val out = corner.moved(Offset.Zero, 0.01f, 900f)
        assertEquals(900f, out.side)
        assertEquals(700f, out.left)
        assertEquals(0f, out.top)
    }

    private class FakePhotos : PhotoRepository {
        val kept = MutableStateFlow<ByteArray?>(null)
        var result: Outcome<Unit> = Outcome.Success(Unit)
        override fun observe() = kept
        override suspend fun refresh() = Outcome.Success(Unit)
        override suspend fun set(jpeg: ByteArray) = result.also { if (it is Outcome.Success) kept.value = jpeg }
        override suspend fun remove() = result.also { if (it is Outcome.Success) kept.value = null }
    }

    private object Picture : ImageBitmap {
        override val width = 4
        override val height = 4
        override val colorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    @Test
    fun aPickedPictureIsPlacedSavedShownAndRemoved() = runTest {
        val photos = FakePhotos()
        val vm = PhotoViewModel(photos, UnconfinedTestDispatcher()) { Picture }
        assertNull(vm.state.value.photo)
        vm.picked(Picture)
        assertNotNull(vm.state.value.cropping)
        vm.use { byteArrayOf(1) }
        assertNull(vm.state.value.cropping)
        assertFalse(vm.state.value.saving)
        assertEquals(Picture, vm.state.value.photo)
        vm.remove()
        assertNull(vm.state.value.photo)
    }

    @Test
    fun aPictureThatCantBeMadeOrSentSaysSoAndKeepsTheOneBefore() = runTest {
        val photos = FakePhotos().apply { kept.value = byteArrayOf(7) }
        val vm = PhotoViewModel(photos, UnconfinedTestDispatcher()) { Picture }
        vm.use { null }
        assertEquals(PHOTO_UNREADABLE, vm.state.value.error)
        photos.result = Outcome.Failure(AppError.Network)
        vm.use { byteArrayOf(1) }
        assertNotNull(vm.state.value.error)
        assertEquals(Picture, vm.state.value.photo)
        vm.picked(Picture)
        assertNull(vm.state.value.error)
    }
}
