package io.fitplatform.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.MotionDurationScale
import kotlin.coroutines.Continuation
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals

/** With the phone set to less movement, what would move is at once as it ends: not one frame is asked for. */
class StillTest {
    private object Still : MotionDurationScale {
        override val scaleFactor = 0f
    }

    /** There is no clock for frames here, so asking for one fails. */
    private fun still(block: suspend () -> Unit) {
        var end: Result<Unit>? = null
        block.startCoroutine(Continuation(Still) { end = it })
        assertEquals(Result.success(Unit), end)
    }

    @Test
    fun aLampThatGoesOutTonightIsHalfLitAtOnce() {
        val light = Animatable(1f)
        still { light.goOut() }
        assertEquals(0.5f, light.value)
    }

    @Test
    fun aNewSignHangsAtOnce() {
        val swing = Animatable(-14f)
        still { swing.settle() }
        assertEquals(0f, swing.value)
    }
}
