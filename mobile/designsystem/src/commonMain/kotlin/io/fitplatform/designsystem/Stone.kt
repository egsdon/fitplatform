package io.fitplatform.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A distance on a stone by the road: a kilometre of a run, or a record with its time as [small]. */
@Composable
fun Stone(number: String, unit: String, description: String, modifier: Modifier = Modifier, small: String? = null) {
    val type = signType()
    Column(
        modifier.width(116.dp).background(FitColors.Muted, RoundedCornerShape(topStart = 58.dp, topEnd = 58.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            .clearAndSetSemantics { contentDescription = description }
            .padding(start = 12.dp, end = 12.dp, top = 22.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            number, style = type.number.copy(color = TownColors.Ink, textAlign = TextAlign.Center), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = type.number.fontSize, stepSize = 1.sp),
        )
        Text(unit, style = type.name, color = TownColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (small != null) Text(small, Modifier.padding(top = 4.dp), style = type.why, color = TownColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
