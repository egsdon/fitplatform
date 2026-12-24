package io.fitplatform.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TownColorsTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** A street's name reads on every sign, whoever holds it. */
    @Test
    fun wordsReadOnEverySign() {
        for (c in listOf(TownColors.Yours, TownColors.Lamp, TownColors.Nobody) + TownColors.Others) {
            val much = contrast(c, TownColors.textOn(c))
            assertTrue(much >= 6.7f, "$c: $much")
        }
    }

    @Test
    fun othersAreThreeDifferentColours() = assertEquals(3, (TownColors.Others.toSet() - TownColors.Yours).size)
}
