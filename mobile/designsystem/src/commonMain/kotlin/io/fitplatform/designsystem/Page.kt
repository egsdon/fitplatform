package io.fitplatform.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How far the panel's rounded top reaches up over what is behind it. */
val PanelOverlap: Dp = 34.dp

/** The room a [FitPage]'s bar takes under the status bar. */
val PageBarHeight: Dp = 68.dp

/** Whether the page is being scrolled: what is costly and can wait, such as drawing a map, waits until it rests. */
val LocalPageMoving = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Where a title in the page's top says itself, for the bar to show once it has scrolled away. */
val LocalPageTitle = compositionLocalOf<MutableState<String?>?> { null }

/** What a round button in the page's bar stands on: see-through over a sky. */
internal val LocalBarButton = compositionLocalOf { Color.Unspecified }

/**
 * The page every screen is made of: at the top what it is about (a map, a chart, the choices), under the status bar
 * and edge to edge; below it a panel with a rounded top holding the rest. All of it scrolls; [bar] stays, and gets
 * the page's colour behind it once the top has scrolled away.
 *
 * [top] lays itself out from the very top of the screen: [pageTopPadding] clears the status bar and the bar. Its last
 * [PanelOverlap] lies behind the panel.
 */
@Composable
fun FitPage(
    top: @Composable BoxScope.() -> Unit,
    bar: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    /** What the bar says once the top, which said it, has scrolled away. */
    scrolledTitle: String? = null,
    handle: Boolean = false,
    /** Whether a picture fills the top: it then shows behind the bar, until the panel comes up to it. */
    picture: Boolean = false,
    /** Whether the top is a sky whose hills are the page's own ground: the page then goes on from them, without a panel's edge. */
    sky: Boolean = false,
    /** Whether the top has words that slide under the bar. */
    words: Boolean = sky,
    content: LazyListScope.() -> Unit,
) {
    val barBottom = with(LocalDensity.current) { (pageTopPadding() + PanelOverlap).roundToPx() }
    val slack = with(LocalDensity.current) { 8.dp.roundToPx() }
    // The panel has come up to the bar: from here on its parts would show through.
    val scrolled by remember(state, barBottom) {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.layoutInfo.visibleItemsInfo.firstOrNull()?.let { it.offset + it.size <= barBottom } == true && state.canScrollBackward }
    }
    // The words of the top come up to the bar long before the panel does.
    val wordsUnder by remember(state, slack) { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > slack } }
    // What comes up with the page moves into place; what is scrolled to later, or found again on coming back, is just there.
    var settled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (!settled) {
            withTimeoutOrNull(PAGE_FRESH_MS) { snapshotFlow { state.isScrollInProgress }.first { it } }
            settled = true
        }
    }
    val ownTitle = rememberSaveable { mutableStateOf<String?>(null) }
    val entrance = remember(state) { PageEntrance({ !settled }) }
    Box(modifier.fillMaxSize().background(FitColors.Ground)) {
        val list: @Composable () -> Unit = {
            CompositionLocalProvider(LocalPageMoving provides remember(state) { { state.isScrollInProgress } }, LocalPageEntrance provides entrance) {
                LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = 28.dp)) {
                    item(key = "page-top", contentType = "page-top") {
                        Box(Modifier.fillMaxWidth().background(if (sky) FitColors.Ground else FitColors.Top)) {
                            CompositionLocalProvider(LocalAppearDelay provides remember { if (entrance.moving) 0 else null }, LocalPageTitle provides ownTitle) { top() }
                            if (!sky) PanelTop(handle, Modifier.align(Alignment.BottomCenter))
                        }
                    }
                    content()
                    // Clear of the phone's own bar, where the tabs aren't already.
                    item(key = "page-end", contentType = "page-end") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
                }
            }
        }
        if (onRefresh != null) {
            FitPullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) { list() }
        } else {
            list()
        }
        val behind by animateColorAsState(if (scrolled || words && wordsUnder) FitColors.Ground else if (picture || sky) Color.Transparent else FitColors.Top, tween(120))
        Row(
            Modifier.fillMaxWidth().drawBehind { drawRect(behind) }.windowInsetsPadding(WindowInsets.statusBars)
                .heightIn(min = PageBarHeight).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalBarButton provides if (sky) FitColors.Ground.copy(alpha = 0.34f) else FitColors.Lifted) {
                (scrolledTitle ?: ownTitle.value).let { title -> if (title == null) bar() else ScrolledBar(title, scrolled, bar) }
            }
        }
    }
}

/**
 * A page that is whole on the screen, for a short [form]: [top] gets the room the form leaves, less while the keyboard is
 * open. Only where even that is too little, as with very large text, does the form scroll.
 */
@Composable
fun FitFormPage(top: @Composable BoxScope.() -> Unit, bar: @Composable RowScope.() -> Unit, form: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(FitColors.Ground).imePadding()) {
        val most = (maxHeight - pageTopPadding()).coerceAtLeast(LEAST_FORM)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), content = top)
            Column(
                Modifier.widthIn(max = 484.dp).fillMaxWidth().heightIn(max = most).animateContentSize(tween(200)).verticalScroll(rememberScrollState())
                    .navigationBarsPadding().padding(horizontal = LocalSpacing.current.page).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = form,
            )
        }
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).heightIn(min = PageBarHeight).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalBarButton provides FitColors.Ground.copy(alpha = 0.34f)) { bar() }
        }
    }
}

/** What a form gets on the smallest of screens, sideways and with the keyboard open. */
private val LEAST_FORM = 96.dp

/** How long a page that isn't scrolled still counts as coming up. */
private const val PAGE_FRESH_MS = 1500L

/** The bar's buttons with a title between them that shows only while [scrolled]. */
@Composable
private fun RowScope.ScrolledBar(title: String, scrolled: Boolean, bar: @Composable RowScope.() -> Unit) {
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { bar() }
        androidx.compose.animation.AnimatedVisibility(scrolled, Modifier.padding(horizontal = 60.dp), enter = fadeIn(), exit = fadeOut()) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The padding that clears the status bar and the page's bar, for the content of a [FitPage]'s top. */
@Composable
fun pageTopPadding(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + PageBarHeight

/** The status bar's height alone, for a map that runs under both. */
@Composable
fun statusBarPadding(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

/** The panel's rounded top edge, drawn over the bottom of what is behind it. */
@Composable
private fun PanelTop(handle: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(PanelOverlap)
            .background(FitColors.Ground, RoundedCornerShape(topStart = PanelOverlap, topEnd = PanelOverlap)),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (handle) Box(Modifier.padding(top = 12.dp).size(width = 40.dp, height = 5.dp).background(FitColors.Field, CircleShape))
    }
}

/**
 * A part of a page's panel: as wide as reads well, with the page's padding. Parts that are [like] each other, such as
 * the titles in a long list, share what they are built from as they scroll by. As the page comes up the parts rise
 * into place one after another; see [PageEntrance].
 */
fun LazyListScope.part(key: Any? = null, top: Dp = 0.dp, like: String? = null, content: @Composable ColumnScope.() -> Unit) = item(key = key, contentType = like ?: key) {
    PagePart(Modifier.padding(top = top), content)
}

@Composable
fun PagePart(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val entrance = LocalPageEntrance.current
    val delay = remember { entrance?.nextDelay() }
    Box(modifier.fillMaxWidth().risingIn(delay), contentAlignment = Alignment.TopCenter) {
        CompositionLocalProvider(LocalAppearDelay provides delay) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = LocalSpacing.current.page), content = content)
        }
    }
}

/** A part's title, with a short remark at the end of the line. */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, remark: String? = null) {
    Row(modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (remark != null) {
            Text(remark, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
    }
}
