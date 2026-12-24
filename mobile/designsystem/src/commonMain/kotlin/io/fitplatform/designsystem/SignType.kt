package io.fitplatform.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.fitplatform.designsystem.resources.Res
import io.fitplatform.designsystem.resources.barlow_semi_condensed_bold
import io.fitplatform.designsystem.resources.barlow_semi_condensed_semibold
import org.jetbrains.compose.resources.Font

/** The lettering of street signs, narrow so that long names fit: a sign's [name], [why] it hangs loose, and a large [number]. */
@Immutable
class SignType(val name: TextStyle, val why: TextStyle, val number: TextStyle)

@Composable
fun signType(): SignType {
    val family = FontFamily(
        Font(Res.font.barlow_semi_condensed_semibold, FontWeight.SemiBold),
        Font(Res.font.barlow_semi_condensed_bold, FontWeight.Bold),
    )
    return remember(family) {
        SignType(
            name = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 19.sp),
            why = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp),
            // Figures of equal width: a number that counts doesn't shake.
            number = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 56.sp, lineHeight = 58.sp, fontFeatureSettings = "tnum"),
        )
    }
}
