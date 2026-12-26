package io.streethold.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The app's own line icons (24 × 24, 1.8 px stroke). Drawn in code so the app ships
 * no icon font and the set stays visually consistent. Tinted by `Icon` as usual.
 */
object FitIcons {
    val Home: ImageVector by lazy {
        line("Home") {
            moveTo(4f, 10.8f); lineTo(12f, 4f); lineTo(20f, 10.8f); verticalLineTo(20f); horizontalLineTo(4f); close()
        }
    }

    /** Two houses, side by side. */
    val Town: ImageVector by lazy {
        line("Town") {
            moveTo(3.5f, 20f); verticalLineTo(12f); lineTo(8f, 8f); lineTo(12.5f, 12f)
            moveTo(12.5f, 20f); verticalLineTo(5f); horizontalLineTo(20.5f); verticalLineTo(20f)
            moveTo(3.5f, 20f); horizontalLineTo(20.5f)
            moveTo(16.5f, 9f); verticalLineTo(11f)
            moveTo(16.5f, 14f); verticalLineTo(16f)
        }
    }

    val Activity: ImageVector by lazy {
        line("Activity") {
            moveTo(18.5f, 5f); horizontalLineTo(9f)
            arcToRelative(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, dx1 = 0f, dy1 = 7f)
            horizontalLineTo(15f)
            arcToRelative(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, dx1 = 0f, dy1 = 7f)
            horizontalLineTo(7.8f)
            circle(20f, 5f, 1.7f)
            circle(6f, 19f, 1.8f)
        }
    }

    val Calendar: ImageVector by lazy {
        line("Calendar") {
            moveTo(4f, 6f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(4f); close()
            moveTo(4f, 10f); horizontalLineTo(20f)
            moveTo(8.5f, 3.5f); verticalLineTo(7.5f)
            moveTo(15.5f, 3.5f); verticalLineTo(7.5f)
            moveTo(8f, 14f); horizontalLineTo(10f)
        }
    }

    val Progress: ImageVector by lazy {
        line("Progress") {
            moveTo(3.5f, 17.5f); lineTo(9.5f, 10.5f); lineTo(13.5f, 14f); lineTo(20.5f, 6f)
        }
    }

    /** Two sliders. */
    val Settings: ImageVector by lazy {
        line("Settings") {
            moveTo(3.5f, 8f); horizontalLineTo(12.4f)
            moveTo(17.6f, 8f); horizontalLineTo(20.5f)
            circle(15f, 8f, 2.6f)
            moveTo(3.5f, 16f); horizontalLineTo(6.4f)
            moveTo(11.6f, 16f); horizontalLineTo(20.5f)
            circle(9f, 16f, 2.6f)
        }
    }

    val People: ImageVector by lazy {
        line("People") {
            circle(9f, 8.5f, 3.4f)
            moveTo(2.8f, 19.5f)
            curveTo(2.8f, 16.2f, 5.6f, 14.5f, 9f, 14.5f)
            curveTo(12.4f, 14.5f, 15.2f, 16.2f, 15.2f, 19.5f)
            moveTo(15.6f, 5.4f)
            arcToRelative(3.4f, 3.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, dx1 = 0f, dy1 = 6.3f)
            moveTo(17.6f, 14.9f)
            curveTo(19.9f, 15.5f, 21.2f, 17f, 21.2f, 19.5f)
        }
    }

    val Profile: ImageVector by lazy {
        line("Profile") {
            moveTo(8f, 8f)
            arcToRelative(4f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 8f, dy1 = 0f)
            arcToRelative(4f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = -8f, dy1 = 0f)
            moveTo(4f, 20.5f)
            curveTo(4f, 16.5f, 7.5f, 14.5f, 12f, 14.5f)
            curveTo(16.5f, 14.5f, 20f, 16.5f, 20f, 20.5f)
        }
    }

    val Camera: ImageVector by lazy {
        line("Camera") {
            moveTo(3.5f, 7.5f); horizontalLineTo(7.5f); lineTo(9f, 5f); horizontalLineTo(15f); lineTo(16.5f, 7.5f); horizontalLineTo(20.5f)
            verticalLineTo(19f); horizontalLineTo(3.5f); close()
            circle(12f, 13f, 3.4f)
        }
    }

    /** Hills in a frame. */
    val Picture: ImageVector by lazy {
        line("Picture") {
            moveTo(3.5f, 5f); horizontalLineTo(20.5f); verticalLineTo(19f); horizontalLineTo(3.5f); close()
            moveTo(3.5f, 16f); lineTo(9f, 11f); lineTo(13f, 14.8f); lineTo(16f, 12.4f); lineTo(20.5f, 16f)
            circle(15.6f, 8.8f, 1.2f)
        }
    }

    val Watch: ImageVector by lazy {
        line("Watch") {
            moveTo(7.5f, 7f); horizontalLineTo(16.5f); verticalLineTo(17f); horizontalLineTo(7.5f); close()
            moveTo(9f, 7f); lineTo(10f, 3f); horizontalLineTo(14f); lineTo(15f, 7f)
            moveTo(9f, 17f); lineTo(10f, 21f); horizontalLineTo(14f); lineTo(15f, 17f)
            moveTo(12f, 10f); verticalLineTo(12f); lineTo(13.5f, 13f)
        }
    }

    val Upload: ImageVector by lazy {
        line("Upload") {
            moveTo(12f, 16f); verticalLineTo(4f)
            moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f)
            moveTo(4f, 15f); verticalLineTo(20f); horizontalLineTo(20f); verticalLineTo(15f)
        }
    }

    val SignOut: ImageVector by lazy {
        line("SignOut") {
            moveTo(14f, 4f); horizontalLineTo(19f); verticalLineTo(20f); horizontalLineTo(14f)
            moveTo(10f, 8f); lineTo(6f, 12f); lineTo(10f, 16f)
            moveTo(6f, 12f); horizontalLineTo(15f)
        }
    }

    val Back: ImageVector by lazy {
        line("Back") {
            moveTo(14.5f, 5.5f); lineTo(8f, 12f); lineTo(14.5f, 18.5f)
        }
    }

    /** The way goes right; mirrored, left. */
    val TurnRight: ImageVector by lazy {
        line("TurnRight") {
            moveTo(6f, 20f); verticalLineTo(13f); arcTo(4f, 4f, 0f, false, true, 10f, 9f); horizontalLineTo(19f)
            moveTo(14.5f, 4.5f); lineTo(19f, 9f); lineTo(14.5f, 13.5f)
        }
    }

    val TurnBack: ImageVector by lazy {
        line("TurnBack") {
            moveTo(17f, 20f); verticalLineTo(9f); arcTo(4.5f, 4.5f, 0f, false, false, 8f, 9f); verticalLineTo(18f)
            moveTo(4f, 14f); lineTo(8f, 18f); lineTo(12f, 14f)
        }
    }

    val Straight: ImageVector by lazy {
        line("Straight") {
            moveTo(12f, 20f); verticalLineTo(4.5f)
            moveTo(6.5f, 10f); lineTo(12f, 4.5f); lineTo(17.5f, 10f)
        }
    }

    /** Four corners pointing out: open full screen. */
    val Expand: ImageVector by lazy {
        line("Expand") {
            moveTo(14f, 4f); horizontalLineTo(20f); verticalLineTo(10f)
            moveTo(20f, 4f); lineTo(13.8f, 10.2f)
            moveTo(10f, 20f); horizontalLineTo(4f); verticalLineTo(14f)
            moveTo(4f, 20f); lineTo(10.2f, 13.8f)
        }
    }

    /** The sign on the app's icon, a road bending over it: go for a run. Filled, and larger than the others. */
    val RunSign: ImageVector by lazy {
        ImageVector.Builder("RunSign", 44.dp, 44.dp, 60f, 60f).apply {
            addGroup(translationX = -24f, translationY = -24f)
            addPath(PathParser().parsePathString(RUN_SIGN).toNodes(), PathFillType.EvenOdd, fill = SolidColor(Color.Black))
            clearGroup()
        }.build()
    }

    /** A ring with a full dot in it, as on every recorder. */
    val Record: ImageVector by lazy {
        line("Record") {
            moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 12f, 21f); arcTo(9f, 9f, 0f, true, true, 12f, 3f); close()
            // Rings close enough to read as full.
            moveTo(12f, 9f); arcTo(3f, 3f, 0f, true, true, 12f, 15f); arcTo(3f, 3f, 0f, true, true, 12f, 9f); close()
            moveTo(12f, 11f); arcTo(1f, 1f, 0f, true, true, 12f, 13f); arcTo(1f, 1f, 0f, true, true, 12f, 11f); close()
        }
    }

    /** A box with an arrow going up out of it: send this somewhere. */
    val Play: ImageVector by lazy {
        line("Play") { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
    }

    val Pause: ImageVector by lazy {
        line("Pause") {
            moveTo(9f, 5.5f); verticalLineTo(18.5f)
            moveTo(15f, 5.5f); verticalLineTo(18.5f)
        }
    }

    val Eye: ImageVector by lazy {
        line("Eye") {
            moveTo(2.8f, 12f)
            curveTo(6.6f, 5.4f, 17.4f, 5.4f, 21.2f, 12f)
            curveTo(17.4f, 18.6f, 6.6f, 18.6f, 2.8f, 12f)
            close()
            moveTo(9.2f, 12f)
            arcToRelative(2.8f, 2.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 5.6f, dy1 = 0f)
            arcToRelative(2.8f, 2.8f, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = -5.6f, dy1 = 0f)
        }
    }

    val Share: ImageVector by lazy {
        line("Share") {
            moveTo(12f, 3.5f); verticalLineTo(14.5f)
            moveTo(8f, 7.5f); lineTo(12f, 3.5f); lineTo(16f, 7.5f)
            moveTo(9f, 10f); horizontalLineTo(6f); verticalLineTo(20.5f); horizontalLineTo(18f); verticalLineTo(10f); horizontalLineTo(15f)
        }
    }

    /** A pencil. */
    val Filter: ImageVector by lazy {
        line("Filter") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(7f, 12f); lineTo(17f, 12f)
            moveTo(10f, 17f); lineTo(14f, 17f)
        }
    }

    val Lock: ImageVector by lazy {
        line("Lock") {
            moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(8.5f, 11f); lineTo(8.5f, 7.5f); curveTo(8.5f, 3f, 15.5f, 3f, 15.5f, 7.5f); lineTo(15.5f, 11f)
        }
    }

    val Bell: ImageVector by lazy {
        line("Bell") {
            moveTo(5f, 17f); curveTo(7f, 15f, 6.5f, 13f, 6.5f, 10.5f); curveTo(6.5f, 2.8f, 17.5f, 2.8f, 17.5f, 10.5f); curveTo(17.5f, 13f, 17f, 15f, 19f, 17f); close()
            moveTo(10f, 20f); curveTo(11f, 21f, 13f, 21f, 14f, 20f)
        }
    }

    /** A folded map. */
    val Map: ImageVector by lazy {
        line("Map") {
            moveTo(3.5f, 6.5f); lineTo(9f, 4f); lineTo(15f, 6.5f); lineTo(20.5f, 4f); lineTo(20.5f, 17.5f); lineTo(15f, 20f); lineTo(9f, 17.5f); lineTo(3.5f, 20f); close()
            moveTo(9f, 4f); lineTo(9f, 17.5f)
            moveTo(15f, 6.5f); lineTo(15f, 20f)
        }
    }

    /** Sends the page back to the road. */
    val Road: ImageVector by lazy {
        line("Road") {
            moveTo(9f, 4f); lineTo(4f, 20f)
            moveTo(15f, 4f); lineTo(20f, 20f)
            moveTo(12f, 5f); lineTo(12f, 8f)
            moveTo(12f, 11f); lineTo(12f, 14f)
            moveTo(12f, 17f); lineTo(12f, 20f)
        }
    }

    val Edit: ImageVector by lazy {
        line("Edit") {
            moveTo(4f, 20f); lineTo(5f, 15.5f); lineTo(16.5f, 4f); lineTo(20f, 7.5f); lineTo(8.5f, 19f); close()
            moveTo(14f, 6.5f); lineTo(17.5f, 10f)
        }
    }

    val Close: ImageVector by lazy {
        line("Close") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }

    val Trash: ImageVector by lazy {
        line("Trash") {
            moveTo(4.5f, 7f); horizontalLineTo(19.5f)
            moveTo(9f, 7f); verticalLineTo(4f); horizontalLineTo(15f); verticalLineTo(7f)
            moveTo(6.5f, 7f); lineTo(7.5f, 20f); horizontalLineTo(16.5f); lineTo(17.5f, 7f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        line("ChevronLeft") { moveTo(14.5f, 5.5f); lineTo(8f, 12f); lineTo(14.5f, 18.5f) }
    }

    val ChevronRight: ImageVector by lazy {
        line("ChevronRight") { moveTo(9.5f, 5.5f); lineTo(16f, 12f); lineTo(9.5f, 18.5f) }
    }

    val ChevronUp: ImageVector by lazy {
        line("ChevronUp") { moveTo(5.5f, 14.5f); lineTo(12f, 8f); lineTo(18.5f, 14.5f) }
    }

    val ChevronDown: ImageVector by lazy {
        line("ChevronDown") { moveTo(5.5f, 9.5f); lineTo(12f, 16f); lineTo(18.5f, 9.5f) }
    }

    val Plus: ImageVector by lazy {
        line("Plus") {
            moveTo(12f, 5f); verticalLineTo(19f)
            moveTo(5f, 12f); horizontalLineTo(19f)
        }
    }

    val Check: ImageVector by lazy {
        line("Check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    }

    val Minus: ImageVector by lazy {
        line("Minus") {
            moveTo(5f, 12f); horizontalLineTo(19f)
        }
    }

    val More: ImageVector by lazy {
        line("More") {
            circle(5f, 12f, 0.7f)
            circle(12f, 12f, 0.7f)
            circle(19f, 12f, 0.7f)
        }
    }

    val Dumbbell: ImageVector by lazy {
        line("Dumbbell") {
            moveTo(7f, 7f); verticalLineTo(17f)
            moveTo(17f, 7f); verticalLineTo(17f)
            moveTo(3.8f, 9.5f); verticalLineTo(14.5f)
            moveTo(20.2f, 9.5f); verticalLineTo(14.5f)
            moveTo(7f, 12f); horizontalLineTo(17f)
        }
    }

    val Bike: ImageVector by lazy {
        line("Bike") {
            circle(5.8f, 15.5f, 3.4f)
            circle(18.2f, 15.5f, 3.4f)
            moveTo(5.8f, 15.5f); lineTo(9.5f, 8.5f); horizontalLineTo(15.2f); lineTo(18.2f, 15.5f)
            moveTo(8.3f, 6f); horizontalLineTo(11f)
            moveTo(10f, 8.8f); lineTo(12.6f, 15f); lineTo(15.2f, 8.5f); verticalLineTo(5.5f); horizontalLineTo(17.2f)
        }
    }

    val Wave: ImageVector by lazy {
        line("Wave") {
            moveTo(3f, 9.5f); curveTo(5.2f, 7.2f, 7f, 7.2f, 9f, 9.5f); curveTo(11f, 11.8f, 13f, 11.8f, 15f, 9.5f); curveTo(17f, 7.2f, 18.8f, 7.2f, 21f, 9.5f)
            moveTo(3f, 15.5f); curveTo(5.2f, 13.2f, 7f, 13.2f, 9f, 15.5f); curveTo(11f, 17.8f, 13f, 17.8f, 15f, 15.5f); curveTo(17f, 13.2f, 18.8f, 13.2f, 21f, 15.5f)
        }
    }

    private fun PathBuilder.heart() {
        moveTo(12f, 20f); curveTo(6.5f, 16f, 3.5f, 12.8f, 3.5f, 9f); curveTo(3.5f, 6.2f, 5.6f, 4.5f, 7.8f, 4.5f); curveTo(9.6f, 4.5f, 11.2f, 5.5f, 12f, 7.2f)
        curveTo(12.8f, 5.5f, 14.4f, 4.5f, 16.2f, 4.5f); curveTo(18.4f, 4.5f, 20.5f, 6.2f, 20.5f, 9f); curveTo(20.5f, 12.8f, 17.5f, 16f, 12f, 20f); close()
    }

    val Heart: ImageVector by lazy { line("Heart") { heart() } }

    /** Liked. */
    val HeartFull: ImageVector by lazy { line("HeartFull", filled = true) { heart() } }

    /** Something said: a bubble. */
    val Comment: ImageVector by lazy {
        line("Comment") {
            moveTo(7f, 4.5f); lineTo(17f, 4.5f); curveTo(19f, 4.5f, 20.5f, 6f, 20.5f, 8f); lineTo(20.5f, 13f); curveTo(20.5f, 15f, 19f, 16.5f, 17f, 16.5f)
            lineTo(12f, 16.5f); lineTo(7.5f, 20f); lineTo(7.5f, 16.5f); lineTo(7f, 16.5f); curveTo(5f, 16.5f, 3.5f, 15f, 3.5f, 13f); lineTo(3.5f, 8f); curveTo(3.5f, 6f, 5f, 4.5f, 7f, 4.5f); close()
        }
    }

    /** Something extra: a large star with a small one. */
    val Sparkle: ImageVector by lazy {
        line("Sparkle") {
            moveTo(10f, 4f); curveTo(10.7f, 9f, 12f, 10.8f, 17f, 12f); curveTo(12f, 13.2f, 10.7f, 15f, 10f, 20f)
            curveTo(9.3f, 15f, 8f, 13.2f, 3f, 12f); curveTo(8f, 10.8f, 9.3f, 9f, 10f, 4f); close()
            moveTo(18.5f, 3f); verticalLineTo(7f)
            moveTo(16.5f, 5f); horizontalLineTo(20.5f)
        }
    }

    /** A medal on its ribbon: trophies. */
    val Medal: ImageVector by lazy {
        line("Medal") {
            moveTo(8f, 3.5f); lineTo(10.6f, 10.2f)
            moveTo(16f, 3.5f); lineTo(13.4f, 10.2f)
            circle(12f, 15f, 5f)
        }
    }

    /** Early in the day. */
    val Sun: ImageVector by lazy {
        line("Sun") {
            circle(12f, 12f, 4f)
            moveTo(12f, 2.5f); verticalLineTo(4.5f)
            moveTo(12f, 19.5f); verticalLineTo(21.5f)
            moveTo(2.5f, 12f); horizontalLineTo(4.5f)
            moveTo(19.5f, 12f); horizontalLineTo(21.5f)
            moveTo(5.3f, 5.3f); lineTo(6.7f, 6.7f)
            moveTo(17.3f, 17.3f); lineTo(18.7f, 18.7f)
            moveTo(5.3f, 18.7f); lineTo(6.7f, 17.3f)
            moveTo(17.3f, 6.7f); lineTo(18.7f, 5.3f)
        }
    }

    /** Late in the day. */
    val Moon: ImageVector by lazy {
        line("Moon") {
            moveTo(20f, 14.5f)
            arcTo(8f, 8f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 9.5f, y1 = 4f)
            arcTo(6.5f, 6.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, x1 = 20f, y1 = 14.5f)
            close()
        }
    }

    /** Up a hill. */
    val Mountain: ImageVector by lazy {
        line("Mountain") {
            moveTo(2.5f, 19.5f); lineTo(9.5f, 6.5f); lineTo(13.2f, 13.2f); lineTo(15.6f, 9.2f); lineTo(21.5f, 19.5f); close()
        }
    }

    private fun PathBuilder.circle(x: Float, y: Float, r: Float) {
        moveTo(x - r, y)
        arcToRelative(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = 2 * r, dy1 = 0f)
        arcToRelative(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, dx1 = -2 * r, dy1 = 0f)
    }

    private fun line(name: String, filled: Boolean = false, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()

    /** The same drawing as the Android app's ic_launcher_one_color.xml. */
    private const val RUN_SIGN =
            "M50.11,26.39 L51.25,25.52 L52.58,24.97 L54.00,24.78 L55.42,24.97 L56.75,25.52 L57.89,26.39 L81.61,50.11 L82.48,51.25 L83.03,52.58 L83.22,54.00 L83.03,55.42 L82.48,56.75 L81.61,57.89 L57.89,81.61 L56.75,82.48 L55.42,83.03 L54.00,83.22 L52.58,83.03 L51.25,82.48 L50.11,81.61 L26.39,57.89 L25.52,56.75 L24.97,55.42 L24.78,54.00 L24.97,52.58 L25.52,51.25 L26.39,50.11 Z " +
            "M48.49,33.00 L48.33,36.44 L48.47,39.88 L48.89,43.31 L49.52,46.75 L50.28,50.19 L51.07,53.62 L51.74,57.06 L52.17,60.50 L52.23,63.94 L51.79,67.38 L50.78,70.81 L49.14,74.25 L48.51,75.19 L51.24,77.91 L52.23,78.63 L53.39,79.01 L54.61,79.01 L55.77,78.63 L56.76,77.91 L69.98,64.69 L69.62,63.94 L67.57,60.50 L65.26,57.06 L62.81,53.62 L60.36,50.19 L58.04,46.75 L55.97,43.31 L54.21,39.88 L52.85,36.44 L51.89,33.00 Z " +
            "M50.22,37.00 L50.45,38.33 L50.73,39.67 L51.07,41.00 L52.26,41.00 L51.84,39.67 L51.48,38.33 L51.16,37.00 Z " +
            "M52.52,45.50 L53.31,47.50 L54.14,49.50 L55.02,51.50 L56.86,51.50 L55.86,49.50 L54.90,47.50 L54.00,45.50 Z " +
            "M57.38,57.00 L58.51,60.00 L59.40,63.00 L59.98,66.00 L62.72,66.00 L61.95,63.00 L60.87,60.00 L59.57,57.00 Z "
}
