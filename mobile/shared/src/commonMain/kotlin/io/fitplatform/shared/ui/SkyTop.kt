package io.fitplatform.shared.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.LocalPageTitle
import io.fitplatform.designsystem.LocalSky
import io.fitplatform.designsystem.SkyDot
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyLine
import io.fitplatform.designsystem.SkyNow
import io.fitplatform.designsystem.SkyRunner
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.headlineFor
import io.fitplatform.designsystem.pageTopPadding

/**
 * The top of a page: what it is about, on the sky, over hills that are the page's own ground. The picture is as tall as
 * the words need and the hills under them, so large text never runs into the hills. [ground] lies along its foot.
 */
@Composable
fun SkyTop(
    modifier: Modifier = Modifier,
    hills: SkyHills = SmallHills,
    /** Kept free under the words, for the hills and the sun over them. */
    room: Dp = 96.dp,
    height: Dp = 0.dp,
    sky: SkyNow = LocalSky.current,
    lines: List<SkyLine> = emptyList(),
    dots: List<SkyDot> = emptyList(),
    runner: SkyRunner? = null,
    /** How far along the hills the way has been gone, while it is being drawn; see [SkyScene]. */
    gone: (() -> Float)? = null,
    /** How far above the foot words stand on the left; see [SkyScene]. */
    wordsDownTo: Dp? = room.takeIf { it > 0.dp },
    ground: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Box(modifier.fillMaxWidth()) {
        SkyScene(hills, Modifier.matchParentSize(), sky.time, sky.weather, sky.living, lines, dots, runner, gone, wordsDownTo)
        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth().heightIn(min = height)
                .padding(start = 22.dp, end = 22.dp, top = pageTopPadding(), bottom = room),
            content = content,
        )
        ground()
    }
}

/** The hills of a page that isn't about any of its own. */
val SmallHills = SkyHills.plain(0.6f)

/** A page's name on the sky, and a line under it. */
@Composable
fun SkyTitle(title: String, line: String? = null, modifier: Modifier = Modifier, style: TextStyle = headlineFor(title)) {
    val page = LocalPageTitle.current
    LaunchedEffect(title) { page?.value = title }
    Text(title, modifier.testTag(TestTags.SCREEN_TITLE).semantics { heading() }, style = style)
    if (line != null) SkyLineText(line)
}

@Composable
fun SkyLineText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = FitColors.OnSky)
