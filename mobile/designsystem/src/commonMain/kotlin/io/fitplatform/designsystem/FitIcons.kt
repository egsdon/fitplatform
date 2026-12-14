package io.fitplatform.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The app's own line icons (24 × 24, 1.8 px stroke). Drawn in code so the app ships
 * no icon font and the set stays visually consistent. Tinted by `Icon` as usual.
 */
object FitIcons {
    val Home: ImageVector by lazy {
        line("Home") {
            moveTo(3f, 10.5f); lineTo(12f, 3.5f); lineTo(21f, 10.5f)
            moveTo(5.5f, 9f); verticalLineTo(20f); horizontalLineTo(18.5f); verticalLineTo(9f)
            moveTo(10f, 20f); verticalLineTo(14.5f); horizontalLineTo(14f); verticalLineTo(20f)
        }
    }

    val Activity: ImageVector by lazy {
        line("Activity") {
            moveTo(2.5f, 12.5f); horizontalLineTo(6.5f); lineTo(9.5f, 5f); lineTo(14.5f, 19f); lineTo(17.5f, 12.5f)
            horizontalLineTo(21.5f)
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

    val Coach: ImageVector by lazy {
        line("Coach") {
            moveTo(11f, 4f); lineTo(12.8f, 9.2f); lineTo(18f, 11f); lineTo(12.8f, 12.8f)
            lineTo(11f, 18f); lineTo(9.2f, 12.8f); lineTo(4f, 11f); lineTo(9.2f, 9.2f); close()
            moveTo(18.5f, 3f); verticalLineTo(7f)
            moveTo(16.5f, 5f); horizontalLineTo(20.5f)
            moveTo(18f, 17f); verticalLineTo(21f)
            moveTo(16f, 19f); horizontalLineTo(20f)
        }
    }

    val Progress: ImageVector by lazy {
        line("Progress") {
            moveTo(5f, 20f); verticalLineTo(14f)
            moveTo(10f, 20f); verticalLineTo(9f)
            moveTo(15f, 20f); verticalLineTo(12f)
            moveTo(20f, 20f); verticalLineTo(5f)
            moveTo(3f, 21f); horizontalLineTo(21.5f)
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
            moveTo(20f, 12f); horizontalLineTo(4.5f)
            moveTo(10.5f, 5.5f); lineTo(4f, 12f); lineTo(10.5f, 18.5f)
        }
    }

    /** Four corners pointing out: open full screen. */
    val Expand: ImageVector by lazy {
        line("Expand") {
            moveTo(4f, 9.5f); verticalLineTo(4f); horizontalLineTo(9.5f)
            moveTo(14.5f, 4f); horizontalLineTo(20f); verticalLineTo(9.5f)
            moveTo(20f, 14.5f); verticalLineTo(20f); horizontalLineTo(14.5f)
            moveTo(9.5f, 20f); horizontalLineTo(4f); verticalLineTo(14.5f)
        }
    }

    val Close: ImageVector by lazy {
        line("Close") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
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

    private fun line(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()
}
