package io.fitplatform.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** A row that turns something on or off, wherever it is tapped. */
@Composable
fun FitSwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, remark: String? = null, enabled: Boolean = true) =
    FitRow(title, modifier.toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange), remark = remark, enabled = enabled, trailing = { FitSwitch(on) })

/** Only the picture of a switch: what it stands in is what is tapped and read. */
@Composable
private fun FitSwitch(on: Boolean) {
    val ground by animateColorAsState(if (on) FitColors.Accent else FitColors.Field, tween(160), label = "switch")
    val along by animateFloatAsState(if (on) 1f else 0f, tween(160, easing = FitMotion.Ease), label = "switch-knob")
    Spacer(
        Modifier.size(52.dp, 32.dp).drawBehind {
            drawRoundRect(ground, cornerRadius = CornerRadius(size.height / 2))
            val r = size.height / 2 - 4.dp.toPx()
            val from = size.height / 2
            drawCircle(if (on) FitColors.OnAccent else FitColors.White, r, Offset(from + (size.width - 2 * from) * along, size.height / 2))
        },
    )
}
