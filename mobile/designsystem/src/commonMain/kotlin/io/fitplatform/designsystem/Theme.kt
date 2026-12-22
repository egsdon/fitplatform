package io.fitplatform.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
 * The app's look, "Dusk": the sky as it is where you run, and under it a dark page that takes its tint from it. Flat: no
 * shadows and no glow. Orange is for today and the one thing to do; everything else is ink, or a quiet tint of the page.
 *
 * The greys follow the sky ([FitLook], set by [show]), so they are read when something is drawn and never kept in a
 * constant.
 */
object FitColors {
    /** Tints everything with the ground under the sky of [time]. */
    fun show(time: SkyTime) {
        val ground = skyColors(time).ground
        if (ground != look.ground) look = FitLook(ground)
    }

    internal val scheme: ColorScheme get() = look.scheme

    val Accent = Color(0xFFFF8A4F)
    val OnAccent = Color(0xFF14121F)

    /** The page. */
    val Ground: Color get() = look.ground

    /** Cards and bottom sheets. */
    val Top: Color get() = look.top

    /** Buttons and fields on the page. */
    val Raised: Color get() = look.raised

    /** Buttons on [Top]. */
    val Lifted: Color get() = look.lifted

    /** Buttons and fields on [Raised]. */
    val Field: Color get() = look.field
    val Line: Color get() = look.line
    val Ring: Color get() = look.ring
    val White = Color(0xFFFBF3EC)
    val Muted = Color(0xFFB0A9C2)

    /** Words on the sky that matter less than the ones over them. */
    val OnSky = Color(0xFFF0E6F0)

    /** Bars that aren't the one spoken of. */
    val Bar = Color(0xFF6B5064)
    val BarLow = Color(0xFF463847)

    /** Running that is over, beside [Accent] for today and this week. */
    val Ran = Color(0xFF6B5064)

    /** Sleep and the heart: the moon's colour. */
    val Night = Color(0xFFD3CEE6)

    /** Done: the sun's colour. */
    val Done = Color(0xFFFFD9A8)

    /** Last: a look is made of the colours over it, which must be there by then. */
    private var look by mutableStateOf(FitLook(Color(0xFF14121F)))
}

/** The page's own colours over a [ground]: each lies a step lighter on the one before, warm like the light on the hills. */
internal class FitLook(val ground: Color) {
    private fun lit(much: Float) = lerp(ground, Color(0xFFFFF0E6), much)
    val top = lit(0.075f)
    val raised = lit(0.115f)
    val lifted = lit(0.13f)
    val field = lit(0.18f)
    val line = lit(0.14f)
    val ring = lit(0.3f)
    val scheme = colorScheme(this)
}

/** What a number or graph is about, by colour: [line] for what is drawn, [text] for figures. */
enum class FitTone(val line: Color, val text: Color) {
    RUN(FitColors.Accent, FitColors.Accent),
    NIGHT(FitColors.Night, FitColors.White),
    DAY(FitColors.Done, FitColors.White),
}

private fun colorScheme(look: FitLook): ColorScheme = darkColorScheme(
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
    background = look.ground,
    onBackground = FitColors.White,
    surface = look.ground,
    onSurface = FitColors.White,
    surfaceVariant = look.raised,
    onSurfaceVariant = FitColors.Muted,
    surfaceContainerLowest = look.ground,
    surfaceContainerLow = look.top,
    surfaceContainer = look.top,
    surfaceContainerHigh = look.raised,
    surfaceContainerHighest = look.field,
    inverseSurface = FitColors.White,
    inverseOnSurface = FitColors.OnAccent,
    inversePrimary = FitColors.Accent,
    surfaceTint = look.top,
    outline = look.ring,
    outlineVariant = look.line,
    // Errors keep to the orange too, a lighter one that reads on every grey.
    error = Color(0xFFFFB08A),
    onError = FitColors.OnAccent,
    errorContainer = Color(0xFF4A2A2A),
    onErrorContainer = Color(0xFFFFE0D2),
    scrim = Color(0xFF07070F),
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
    large = RoundedCornerShape(22.dp),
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
        colorScheme = FitColors.scheme,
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
