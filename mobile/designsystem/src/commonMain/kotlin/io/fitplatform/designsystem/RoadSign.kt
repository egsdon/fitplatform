package io.fitplatform.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The plate of a wide sign: [color], with a [line] just inside its edge. */
fun Modifier.signPlate(color: Color, line: Color): Modifier = drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(8.dp.toPx()))
    val inset = 4.dp.toPx()
    drawRoundRect(line, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2), CornerRadius(5.dp.toPx()), Stroke(1.5.dp.toPx()))
}

/**
 * A wide sign over the road: what comes next as [title], more about it as [line], and how far as [value] or something
 * to press as [end]. [mirrored] turns [icon] the other way round.
 */
@Composable
fun RoadSign(
    title: String,
    modifier: Modifier = Modifier,
    line: String? = null,
    icon: ImageVector? = null,
    mirrored: Boolean = false,
    value: String? = null,
    color: Color = TownColors.Yours,
    end: (@Composable () -> Unit)? = null,
) {
    val type = signType()
    val words = TownColors.textOn(color)
    val large = type.name.copy(fontSize = 22.sp, lineHeight = 24.sp)
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = end == null) { }.signPlate(color, words).heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(38.dp).graphicsLayer { scaleX = if (mirrored) -1f else 1f }, tint = words)
        Column(Modifier.weight(1f)) {
            Text(title, style = large, color = words, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = type.why.copy(fontSize = 15.sp, lineHeight = 18.sp), color = words, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) Text(value, style = large, color = words, maxLines = 1)
        end?.invoke()
    }
}
