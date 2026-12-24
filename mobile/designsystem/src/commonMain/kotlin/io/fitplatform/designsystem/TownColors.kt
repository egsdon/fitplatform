package io.fitplatform.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Whose is what in the town. */
object TownColors {
    val Yours = FitColors.Accent

    /** Lit lamps and windows. */
    val Lamp = FitColors.Done
    val Nobody = Color(0xFF4B4362)
    val Tree = Color(0xFF3F5A58)

    /** A house, and its windows while they are dark. */
    val Wall = Color(0xFF3B3354)
    val Glass = Color(0xFF1B172A)

    /** The first few others keep a colour each, told apart by eye and by name. */
    val Others = listOf(Color(0xFF5EA1E9), Color(0xFFF28BB0), Color(0xFFF5E07A))

    /** Words on light colours. */
    val Ink = FitColors.OnAccent

    fun textOn(color: Color): Color = if (color.luminance() > 0.18f) Ink else FitColors.White
}
