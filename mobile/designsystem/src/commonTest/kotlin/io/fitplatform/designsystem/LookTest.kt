package io.fitplatform.designsystem

import androidx.compose.material3.contentColorFor
import kotlin.test.Test
import kotlin.test.assertEquals

class LookTest {
    /** The look the app starts with, before it knows the sky, is made of the finished colours. */
    @Test
    fun theFirstLookIsComplete() {
        val first = FitColors.scheme
        assertEquals(FitColors.White, first.onBackground)
        assertEquals(FitColors.White, first.contentColorFor(FitColors.Top))
        assertEquals(FitColors.Accent, first.primary)
    }

    /** Text without a colour of its own takes the one that goes with what is under it: white, at every minute of the day. */
    @Test
    fun textIsWhiteOnEveryGroundOfTheDay() {
        val wrong = mutableListOf<String>()
        for (minute in 0 until 24 * 60) for (later in 0..90 step 3) {
            val look = FitLook(skyColors(SkyTime(minute / 60f, sunrise = 7f + later / 60f, sunset = 16f + later / 60f)).ground)
            listOf("ground" to look.ground, "top" to look.top).forEach { (name, color) ->
                val text = look.scheme.contentColorFor(color)
                if (text != FitColors.White) wrong += "$minute $name $color -> $text"
            }
        }
        assertEquals(emptyList(), wrong.take(12), "${wrong.size} of them")
    }
}
