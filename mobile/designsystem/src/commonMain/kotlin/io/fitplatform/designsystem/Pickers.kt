package io.fitplatform.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What can be done in a [FitSheet] besides showing things: closing it, sliding down first. */
interface SheetScope {
    /** Slides the sheet away, then does [then]. */
    fun close(then: () -> Unit = {})
}

/**
 * A pop-up from the bottom, for one choice: [title] says what is chosen so far, [buttons] stay at the bottom.
 * [draggable] off for a sheet with wheels, whose turning would otherwise pull the sheet down.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    draggable: Boolean = true,
    buttons: (@Composable RowScope.(SheetScope) -> Unit)? = null,
    content: @Composable ColumnScope.(SheetScope) -> Unit,
) {
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val sheet = remember {
        object : SheetScope {
            override fun close(then: () -> Unit) {
                scope.launch { state.hide() }.invokeOnCompletion {
                    dismiss()
                    then()
                }
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        sheetGesturesEnabled = draggable,
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        containerColor = FitColors.Top,
        contentColor = FitColors.White,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.66f),
        // Material's own handle, for its name to screen readers in the phone's language; with less air around it.
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                Modifier.height(31.dp).wrapContentHeight(unbounded = true),
                width = 40.dp, height = 5.dp, shape = CircleShape, color = FitColors.Ring,
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 20.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 14.dp)) { content(sheet) }
            if (buttons != null) {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons(sheet) }
            }
        }
    }
}

/** One wheel of a [FitWheels]: [selected] is an index into [values]. */
class WheelColumn(
    /** What the wheel sets, for screen readers: "Minutes". */
    val label: String,
    val values: List<String>,
    val selected: Int,
    /** Shown after the value: "min". */
    val unit: String? = null,
    val width: Dp = 64.dp,
    val onSelect: (Int) -> Unit,
)

private const val ROWS_SHOWN = 5

/** Wheels side by side, the chosen values in the band across the middle: turn them, or tap a value. */
@Composable
fun FitWheels(columns: List<WheelColumn>, modifier: Modifier = Modifier) {
    // Tall enough for a tap target, and for the digits at any text size.
    val row = with(LocalDensity.current) { max(48.dp, 40.sp.toDp()) }
    Box(modifier.fillMaxWidth().height(row * ROWS_SHOWN), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(row).background(FitColors.Field, MaterialTheme.shapes.medium))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            columns.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Other values are another wheel, which starts where it should.
                    key(c.values) { Wheel(c, row) }
                    if (c.unit != null) Text(c.unit, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
                }
            }
        }
    }
}

@Composable
private fun Wheel(column: WheelColumn, row: Dp) {
    val last = column.values.lastIndex
    val list = rememberLazyListState(initialFirstVisibleItemIndex = column.selected.coerceIn(0, maxOf(0, last)))
    val rowPx = with(LocalDensity.current) { row.toPx() }
    val centre by remember(list, rowPx) {
        derivedStateOf { (list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0).coerceIn(0, last) }
    }
    val current by rememberUpdatedState(column)
    // Turned by the screen itself, to show a value chosen some other way: not a choice to report.
    var turning by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        snapshotFlow { centre }.collect { if (!turning && it != current.selected) current.onSelect(it) }
    }
    LaunchedEffect(column.selected) {
        if (column.selected != centre && !list.isScrollInProgress) {
            turning = true
            try {
                list.animateScrollToItem(column.selected)
            } finally {
                turning = false
            }
        }
    }
    val scope = rememberCoroutineScope()
    LazyColumn(
        state = list,
        flingBehavior = rememberSnapFlingBehavior(list),
        contentPadding = PaddingValues(vertical = row * (ROWS_SHOWN / 2)),
        modifier = Modifier.width(column.width).height(row * ROWS_SHOWN).clearAndSetSemantics {
            // One adjustable control, as a slider is, rather than a list of sixty numbers.
            contentDescription = column.label
            stateDescription = listOfNotNull(column.values.getOrNull(column.selected), column.unit).joinToString(" ")
            progressBarRangeInfo = ProgressBarRangeInfo(column.selected.toFloat(), 0f..maxOf(1, last).toFloat(), maxOf(0, last - 1))
            setProgress { to ->
                column.onSelect(to.roundToInt().coerceIn(0, last))
                true
            }
        },
    ) {
        items(column.values.size) { i ->
            val away = abs(i - centre)
            Box(
                Modifier.fillMaxWidth().height(row).clickable(interactionSource = null, indication = null) { scope.launch { list.animateScrollToItem(i) } },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    column.values[i],
                    style = if (away == 0) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                    color = when (away) {
                        0 -> FitColors.White
                        1 -> Color(0xFF8A8F98)
                        else -> Color(0xFF5A5F68)
                    },
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** A ready-made value to tap, with what it is: "Your 10K pace", "4:22". White when it is the one chosen. */
@Composable
fun PickTile(value: String, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = null, selected: Boolean = false, container: Color = FitColors.Field) {
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            this.selected = selected
            role = Role.RadioButton
        },
        shape = MaterialTheme.shapes.medium,
        color = if (selected) FitColors.White else container,
        contentColor = if (selected) FitColors.OnAccent else FitColors.White,
    ) {
        Column(
            Modifier.heightIn(min = if (label != null) 64.dp else 48.dp).padding(horizontal = if (label != null) 16.dp else 4.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = if (label != null) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) FitColors.Bar else FitColors.Muted)
            Text(value, style = if (label != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false)
        }
    }
}

/** [tiles] in rows of [columns], each as wide and as high as the next. */
@Composable
fun TileGrid(tiles: List<@Composable (Modifier) -> Unit>, modifier: Modifier = Modifier, columns: Int = 2) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** What has been picked, with its name over it. Tapping it opens the choice: nothing is typed here. */
@Composable
fun PickField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = FitIcons.ChevronDown,
    error: String? = null,
    container: Color = FitColors.Raised,
    /** The value isn't one yet: "Pick a day". */
    unset: Boolean = false,
) {
    Column(modifier) {
        Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = container, contentColor = FitColors.White) {
            Row(Modifier.heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = FitColors.Muted)
                    Text(
                        value,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (unset) FitColors.Muted else FitColors.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (icon != null) Icon(icon, null, Modifier.padding(start = 8.dp).size(20.dp), tint = FitColors.Muted)
            }
        }
        if (error != null) FieldError(error)
    }
}

/** What is wrong with the field above it. */
@Composable
fun FieldError(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 16.dp, top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

/** A number changed one at a time with − and +. */
@Composable
fun FitStepper(
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    lessLabel: String,
    moreLabel: String,
    modifier: Modifier = Modifier,
    container: Color = FitColors.Lifted,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RoundButton(FitIcons.Minus, lessLabel, { onChange((value - 1).coerceIn(range)) }, container = container, enabled = value > range.first, content = if (value > range.first) FitColors.White else FitColors.Ring)
        Text(
            value.toString(),
            Modifier.width(48.dp),
            style = MaterialTheme.typography.titleLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        RoundButton(FitIcons.Plus, moreLabel, { onChange((value + 1).coerceIn(range)) }, container = container, enabled = value < range.last, content = if (value < range.last) FitColors.White else FitColors.Ring)
    }
}
