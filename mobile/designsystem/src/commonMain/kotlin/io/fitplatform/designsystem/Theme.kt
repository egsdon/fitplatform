package io.fitplatform.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Brand palette: "volt" lime accent on graphite, built for outdoor glanceability. */
object FitColors {
    val Volt = Color(0xFFC6F432)
    val VoltDeep = Color(0xFF3D6B00)
    val Cyan = Color(0xFF3DD6F5)
    val CyanDeep = Color(0xFF006A80)
    val Ember = Color(0xFFFF6B4A)
    val Graphite900 = Color(0xFF0B0D10)
    val Graphite800 = Color(0xFF14171C)
    val Graphite700 = Color(0xFF1C2027)
    val Graphite600 = Color(0xFF2A2F38)
    val Graphite300 = Color(0xFF9AA3B2)
    val Mist50 = Color(0xFFF6F7F9)
    val Mist100 = Color(0xFFECEEF2)
    val Mist300 = Color(0xFFCDD2DB)
    val Ink = Color(0xFF12151A)
}

private val DarkColors: ColorScheme = darkColorScheme(
    primary = FitColors.Volt,
    onPrimary = Color(0xFF10140A),
    primaryContainer = Color(0xFF2B3A06),
    onPrimaryContainer = FitColors.Volt,
    secondary = FitColors.Cyan,
    onSecondary = Color(0xFF00222B),
    // Selected chips and segmented buttons use the secondary container: keep them on-brand.
    secondaryContainer = Color(0xFF2B3A06),
    onSecondaryContainer = FitColors.Volt,
    tertiary = FitColors.Ember,
    background = FitColors.Graphite900,
    onBackground = Color(0xFFE9ECF1),
    surface = FitColors.Graphite900,
    onSurface = Color(0xFFE9ECF1),
    surfaceVariant = FitColors.Graphite700,
    onSurfaceVariant = FitColors.Graphite300,
    surfaceContainerLowest = Color(0xFF07080A),
    surfaceContainerLow = FitColors.Graphite800,
    surfaceContainer = FitColors.Graphite800,
    surfaceContainerHigh = FitColors.Graphite700,
    surfaceContainerHighest = FitColors.Graphite600,
    outline = Color(0xFF3A404B),
    outlineVariant = FitColors.Graphite600,
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A06),
)

private val LightColors: ColorScheme = lightColorScheme(
    primary = FitColors.VoltDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDF7A0),
    onPrimaryContainer = Color(0xFF142100),
    secondary = FitColors.CyanDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF7A0),
    onSecondaryContainer = Color(0xFF142100),
    tertiary = Color(0xFFC2410C),
    background = FitColors.Mist50,
    onBackground = FitColors.Ink,
    surface = FitColors.Mist50,
    onSurface = FitColors.Ink,
    surfaceVariant = FitColors.Mist100,
    onSurfaceVariant = Color(0xFF4F5866),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = FitColors.Mist100,
    surfaceContainerHighest = FitColors.Mist300,
    outline = Color(0xFFB4BBC6),
    outlineVariant = FitColors.Mist300,
    error = Color(0xFFB3261E),
)

private val base = Typography()

private val FitTypography = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
)

private val FitShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class Spacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    /** Horizontal page padding; widened on tablets by the screens. */
    val page: Dp = 20.dp,
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }

/** Big tabular numbers for stats (pace, distance, HR). */
val MetricTextStyle = TextStyle(fontWeight = FontWeight.Black, fontSize = 34.sp, letterSpacing = (-1).sp)

@Composable
fun FitTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FitTypography,
        shapes = FitShapes,
        content = content,
    )
}
