package io.fitplatform.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.fitplatform.designsystem.resources.Res
import io.fitplatform.designsystem.resources.instrument_sans_bold
import io.fitplatform.designsystem.resources.instrument_sans_medium
import io.fitplatform.designsystem.resources.instrument_sans_regular
import io.fitplatform.designsystem.resources.instrument_sans_semibold
import org.jetbrains.compose.resources.Font

/**
 * The app's look, "Map": black, white and greys with one orange, always dark. Flat: no shadows, no gradients, no
 * second colour. A lighter grey lies on top of a darker one: [Ground], then [Top] and [Raised], then [Lifted], then [Field].
 */
object FitColors {
    val Accent = Color(0xFFFF6B2C)
    val OnAccent = Color(0xFF111214)

    /** The page and its rounded panel. */
    val Ground = Color(0xFF131417)

    /** Behind the top of a page, cards and bottom sheets. */
    val Top = Color(0xFF1B1D21)

    /** Buttons and fields on the page. */
    val Raised = Color(0xFF24262A)

    /** Buttons on [Top]. */
    val Lifted = Color(0xFF2A2D33)

    /** Buttons and fields on [Raised]. */
    val Field = Color(0xFF33363D)
    val Line = Color(0xFF2A2D33)
    val Ring = Color(0xFF4A4E57)
    val White = Color(0xFFF5F6F7)
    val Muted = Color(0xFF9BA0A8)

    /** Bars that aren't the one spoken of. */
    val Bar = Color(0xFF4A4E57)
    val BarLow = Color(0xFF3B3F47)

    /** Running that is over, beside [Accent] for today and this week. */
    val Ran = Color(0xFFA3532F)

    /** Sleep and the heart. */
    val Night = Color(0xFF7C6FF0)

    /** Done, and the day's energy: battery, stress, steps. */
    val Done = Color(0xFF22A88A)
}

/** What a number or graph is about, by colour: [line] for what is drawn, [text] for figures, lighter so they read well. */
enum class FitTone(val line: Color, val text: Color) {
    RUN(FitColors.Accent, FitColors.Accent),
    NIGHT(FitColors.Night, Color(0xFFABA2FF)),
    DAY(FitColors.Done, Color(0xFF55CDB0)),
}

private val Colors: ColorScheme = darkColorScheme(
    primary = FitColors.Accent,
    onPrimary = FitColors.OnAccent,
    primaryContainer = FitColors.White,
    onPrimaryContainer = FitColors.OnAccent,
    secondary = FitColors.White,
    onSecondary = FitColors.OnAccent,
    secondaryContainer = FitColors.White,
    onSecondaryContainer = FitColors.OnAccent,
    tertiary = FitColors.Muted,
    onTertiary = FitColors.OnAccent,
    background = FitColors.Ground,
    onBackground = FitColors.White,
    surface = FitColors.Ground,
    onSurface = FitColors.White,
    surfaceVariant = FitColors.Raised,
    onSurfaceVariant = FitColors.Muted,
    surfaceContainerLowest = Color(0xFF0E0F11),
    surfaceContainerLow = FitColors.Top,
    surfaceContainer = FitColors.Top,
    surfaceContainerHigh = FitColors.Raised,
    surfaceContainerHighest = FitColors.Field,
    inverseSurface = FitColors.White,
    inverseOnSurface = FitColors.OnAccent,
    inversePrimary = FitColors.Accent,
    surfaceTint = FitColors.Top,
    outline = FitColors.Ring,
    outlineVariant = FitColors.Line,
    // Errors keep to the orange too, a lighter one that reads on every grey.
    error = Color(0xFFFF9A6E),
    onError = FitColors.OnAccent,
    errorContainer = Color(0xFF3A2318),
    onErrorContainer = Color(0xFFFFD9C8),
    scrim = Color(0xFF08090A),
)

@Composable
private fun instrumentSans() = FontFamily(
    Font(Res.font.instrument_sans_regular, FontWeight.Normal),
    Font(Res.font.instrument_sans_medium, FontWeight.Medium),
    Font(Res.font.instrument_sans_semibold, FontWeight.SemiBold),
    Font(Res.font.instrument_sans_bold, FontWeight.Bold),
)

private fun typography(family: FontFamily): Typography {
    fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) =
        TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)
    return Typography(
        displayLarge = style(72, 76, FontWeight.Bold, -0.05),
        displayMedium = style(56, 60, FontWeight.Bold, -0.05),
        displaySmall = style(44, 48, FontWeight.Bold, -0.045),
        headlineLarge = style(34, 39, FontWeight.Bold, -0.04),
        headlineMedium = style(28, 34, FontWeight.Bold, -0.035),
        headlineSmall = style(24, 29, FontWeight.Bold, -0.03),
        titleLarge = style(20, 25, FontWeight.Bold, -0.02),
        titleMedium = style(17, 22, FontWeight.SemiBold, -0.01),
        titleSmall = style(15, 20, FontWeight.SemiBold),
        bodyLarge = style(17, 23, FontWeight.Normal),
        bodyMedium = style(15, 21, FontWeight.Normal),
        bodySmall = style(14, 19, FontWeight.Normal),
        labelLarge = style(17, 22, FontWeight.SemiBold, -0.01),
        labelMedium = style(14, 18, FontWeight.Medium),
        labelSmall = style(13, 17, FontWeight.Medium),
    )
}

private val FitShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

@Immutable
data class Spacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    /** Horizontal page padding. */
    val page: Dp = 22.dp,
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }

@Composable
fun FitTheme(content: @Composable () -> Unit) {
    val family = instrumentSans()
    MaterialTheme(
        colorScheme = Colors,
        typography = remember(family) { typography(family) },
        shapes = FitShapes,
        content = content,
    )
}

/** A page's headline, smaller the longer it is, so a workout's full name still fits. */
@Composable
fun headlineFor(text: String): TextStyle = with(MaterialTheme.typography) {
    when {
        text.length <= 11 -> displaySmall
        text.length <= 18 -> headlineLarge
        else -> headlineMedium
    }
}
