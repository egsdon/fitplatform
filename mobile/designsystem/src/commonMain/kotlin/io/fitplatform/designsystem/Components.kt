package io.fitplatform.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The one thing a page wants done: orange, at most one on screen. */
@Composable
fun FitPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) = PillButton(
    text, onClick, modifier, enabled && !loading, loading, icon,
    // Out of reach, it steps back to a grey button.
    container = if (enabled) FitColors.Accent else FitColors.Raised,
    content = if (enabled) FitColors.OnAccent else FitColors.Muted,
)

@Composable
fun FitSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    container: Color = FitColors.Raised,
) = PillButton(text, onClick, modifier, enabled && !loading, loading, icon, container, if (enabled) FitColors.White else FitColors.Muted)

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    loading: Boolean,
    icon: ImageVector?,
    container: Color,
    content: Color,
) {
    Surface(onClick, modifier.heightIn(min = 56.dp), enabled, CircleShape, container, content) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(20.dp), color = content, strokeWidth = 2.dp)
            } else {
                if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Text to tap, for what matters least. */
@Composable
fun FitTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = PaddingValues(horizontal = 12.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = if (enabled) FitColors.White else FitColors.Muted)
    }
}

/** A round button with an icon: Back, Close, add, more. */
@Composable
fun RoundButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = LocalBarButton.current.takeOrElse { FitColors.Lifted },
    content: Color = FitColors.White,
    enabled: Boolean = true,
) {
    // Named itself, not by the icon in it: one piece for screen readers, never without its name while a screen changes.
    Surface(onClick, modifier.size(48.dp).semantics { this.contentDescription = contentDescription }, enabled, CircleShape, container, content) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) }
    }
}

/** A pill on a map or chart that says what is shown, leading to it when [onClick] is given. */
@Composable
fun TopPill(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val inner: @Composable () -> Unit = {
        Row(
            Modifier.heightIn(min = 48.dp).padding(start = 18.dp, end = if (onClick != null) 12.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (onClick != null) Icon(FitIcons.ChevronRight, null, Modifier.size(18.dp), tint = FitColors.Muted)
        }
    }
    if (onClick != null) {
        Surface(onClick, modifier, shape = CircleShape, color = FitColors.Lifted, contentColor = FitColors.White, content = inner)
    } else {
        Surface(modifier, shape = CircleShape, color = FitColors.Lifted, contentColor = FitColors.White, content = inner)
    }
}

/** One line in a narrow column, such as a day of a week: smaller rather than cut off where [text] is too wide for it. */
@Composable
fun TightText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.labelMedium, color: Color = FitColors.White) {
    BasicText(
        text, modifier, style.copy(color = color, textAlign = TextAlign.Center), softWrap = false, maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

/** One of a few choices: white when chosen. */
@Composable
fun FitChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, container: Color = FitColors.Lifted, enabled: Boolean = true) {
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            this.selected = selected
            role = Role.RadioButton
        },
        enabled = enabled,
        shape = CircleShape,
        color = if (selected) FitColors.White else container,
        contentColor = when {
            selected -> FitColors.OnAccent
            enabled -> FitColors.White
            else -> FitColors.Muted
        },
    ) {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

/** A choice between a few things side by side, as wide as the page: Week or Month. */
@Composable
fun <T> FitSegments(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    container: Color = FitColors.Raised,
    tag: ((T) -> String)? = null,
) {
    Row(modifier.fillMaxWidth().background(container, CircleShape).padding(4.dp).selectableGroup()) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f)
                    .then(if (tag != null) Modifier.testTag(tag(value)) else Modifier)
                    .clip(CircleShape)
                    .background(if (on) FitColors.White else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(value) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (on) FitColors.OnAccent else FitColors.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

/**
 * The seven days as round switches. [names] are the days' full names, for screen readers; [initials] what shows. Each
 * is 48 dp to tap: where seven of those don't fit, the row first reaches a little into the margins, then becomes two.
 */
@Composable
fun DayPicker(initials: List<String>, names: List<String>, selected: Set<Int>, onToggle: (Int) -> Unit, modifier: Modifier = Modifier, single: Boolean = false) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val short = DayTarget * 7 - maxWidth
        if (short <= DayReach * 2) {
            val reach = short.coerceAtLeast(0.dp)
            Row(Modifier.wrapContentWidth(unbounded = true).width(maxWidth + reach)) {
                (1..7).forEach { Day(initials[it - 1], names[it - 1], it in selected, single, Modifier.weight(1f)) { onToggle(it) } }
            }
        } else {
            Column {
                (1..7).chunked(4).forEach { days ->
                    Row {
                        days.forEach { Day(initials[it - 1], names[it - 1], it in selected, single, Modifier.width(56.dp)) { onToggle(it) } }
                    }
                }
            }
        }
    }
}

private val DayTarget = 48.dp
private val DayReach = 10.dp

@Composable
private fun Day(initial: String, name: String, on: Boolean, single: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    Box(
        modifier.height(DayTarget).clip(CircleShape)
            .selectable(on, role = if (single) Role.RadioButton else Role.Checkbox, onClick = onToggle)
            .semantics(mergeDescendants = true) { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(44.dp).background(if (on) FitColors.White else FitColors.Raised, CircleShape), contentAlignment = Alignment.Center) {
            Text(initial, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleSmall, color = if (on) FitColors.OnAccent else FitColors.White)
        }
    }
}

@Composable
private fun fieldColors(container: Color): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = container,
    unfocusedContainerColor = container,
    disabledContainerColor = container,
    errorContainerColor = container,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    cursorColor = FitColors.Accent,
    focusedLabelColor = FitColors.Muted,
    unfocusedLabelColor = FitColors.Muted,
    focusedPlaceholderColor = FitColors.Muted,
    unfocusedPlaceholderColor = FitColors.Muted,
)

@Composable
fun FitTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    placeholder: String? = null,
    suffix: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    next: Boolean = false,
    container: Color = FitColors.Raised,
    /** More than one: a longer text, whose Enter key starts a new line. */
    maxLines: Int = 1,
    prefix: String? = null,
    onGo: (() -> Unit)? = null,
) {
    // The keyboard's action key: with [next], on to the field below (a form filled in one go); with [onGo], what the
    // form's button does; otherwise "Done", which closes the keyboard and drops focus, so the keyboard does not
    // reappear when the app resumes.
    val focusManager = LocalFocusManager.current
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        prefix = prefix?.let { { Text(it) } },
        suffix = suffix?.let { { Text(it) } },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = maxLines == 1,
        maxLines = maxLines,
        enabled = enabled,
        keyboardOptions = if (maxLines > 1) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences) else KeyboardOptions(keyboardType = keyboardType, imeAction = if (next) ImeAction.Next else if (onGo != null) ImeAction.Go else ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = { focusManager.clearFocus() },
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
            onGo = { onGo?.invoke() },
        ),
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors(container),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Password input backed by the secure text field (no copy, masked, not offered to the
 * clipboard). Bridges the state-based field to a plain String for ViewModels.
 *
 * [onGo]: the keyboard's action key sends the form, as its button would. Leave it out where that would be too easy
 * (confirming something that can't be undone); the key then just closes the keyboard.
 */
@Composable
fun FitPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    placeholder: String? = null,
    onGo: (() -> Unit)? = null,
    /** The words of the button that shows what was typed, and hides it again; without them there is none. */
    showHide: Pair<String, String>? = null,
    container: Color = FitColors.Raised,
    /** The keyboard's action key goes on to the field below. */
    next: Boolean = false,
) {
    val state = rememberTextFieldState(value)
    val focusManager = LocalFocusManager.current
    val echoes = remember { EchoTracker() }
    val latestOnChange by rememberUpdatedState(onValueChange)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            echoes.sent(text)
            latestOnChange(text)
        }
    }
    LaunchedEffect(value) {
        if (echoes.isExternalChange(value, state.text.toString())) state.setTextAndPlaceCursorAtEnd(value)
    }
    SecureTextField(
        state = state,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        trailingIcon = showHide?.let { (show, hide) -> { FitTextButton(if (shown) hide else show, onClick = { shown = !shown }) } },
        textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (onGo != null) ImeAction.Go else if (next) ImeAction.Next else ImeAction.Done),
        onKeyboardAction = { if (onGo != null) onGo() else if (next) focusManager.moveFocus(FocusDirection.Down) else focusManager.clearFocus() },
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors(container),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Card surface used for grouped content; tappable as a whole when [onClick] is given. */
@Composable
fun FitCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    /** For a card that is one of a set to choose from: true draws it outlined and tells screen readers it is chosen. */
    selected: Boolean? = null,
    padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    shape: Shape = MaterialTheme.shapes.large,
    color: Color = FitColors.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inner: @Composable () -> Unit = { Column(Modifier.padding(padding), content = content) }
    if (onClick != null) {
        val press = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            interactionSource = press,
            modifier = modifier.fillMaxWidth().sinksWhenPressed(press).then(
                if (selected != null) Modifier.semantics { this.selected = selected } else Modifier,
            ),
            shape = shape,
            color = color,
            border = if (selected == true) BorderStroke(2.dp, FitColors.White) else null,
            content = inner,
        )
    } else {
        Surface(modifier.fillMaxWidth(), shape, color, content = inner)
    }
}

/** A thin line between rows. */
@Composable
fun RowLine(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(FitColors.Line))

/** A card of rows, a thin line between one and the next. */
@Composable
fun RowsCard(rows: List<@Composable () -> Unit>, modifier: Modifier = Modifier) {
    FitCard(modifier, padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) RowLine()
            row()
        }
    }
}

/** One line of a list: what it is, a remark under it, and its value; an arrow when it leads somewhere. */
@Composable
fun FitRow(
    title: String,
    modifier: Modifier = Modifier,
    remark: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    titleColor: Color = Color.Unspecified,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) { })
            .heightIn(min = 58.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) titleColor else FitColors.Muted)
            if (remark != null) Text(remark, style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
        }
        if (value != null) {
            Text(value, Modifier.widthIn(max = 190.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
        }
        trailing?.invoke(this)
        if (onClick != null && trailing == null) Icon(FitIcons.ChevronRight, null, Modifier.size(20.dp), tint = FitColors.Muted)
    }
}

/** A number and what it is. */
@Immutable
data class StatValue(val value: String, val label: String, val note: String? = null, val color: Color = FitColors.White)

/** Numbers side by side, [columns] to a row, each over what it is. */
@Composable
fun StatGrid(stats: List<StatValue>, modifier: Modifier = Modifier, columns: Int = 3, style: TextStyle = MaterialTheme.typography.headlineSmall) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        stats.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { s ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
                        Text(s.value, style = style, color = s.color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        Text(s.label, style = MaterialTheme.typography.bodySmall, color = FitColors.Muted)
                        if (s.note != null) Text(s.note, style = MaterialTheme.typography.labelSmall, color = FitColors.Muted)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A few numbers as cards of their own, two by two; the last one wide when it is alone. */
@Composable
fun StatCards(stats: List<StatValue>, modifier: Modifier = Modifier, columns: Int = 2) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        stats.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { s ->
                    FitCard(Modifier.weight(1f).fillMaxHeight(), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                        Column(Modifier.semantics(mergeDescendants = true) { }) {
                            Text(s.value, style = MaterialTheme.typography.headlineMedium, color = s.color, maxLines = 1)
                            Text(s.label, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
                        }
                    }
                }
            }
        }
    }
}

/** How far along something is: green, or orange for what is going on now, over a grey track. */
@Composable
fun FitBar(fraction: Float, modifier: Modifier = Modifier, color: Color = FitColors.Done, height: Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(height).background(FitColors.Field, CircleShape)) {
        if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(height).background(color, CircleShape))
    }
}

/** The round mark at the end of a training day: done, still to do, today's. */
enum class DayState { DONE, TODAY, PLANNED, MISSED, SKIPPED, OTHER }

@Composable
fun DayStateMark(state: DayState, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    Box(
        modifier.size(size).then(
            when (state) {
                DayState.DONE -> Modifier.background(FitColors.Done, CircleShape)
                DayState.OTHER -> Modifier.background(FitColors.Bar, CircleShape)
                DayState.TODAY -> Modifier.border(2.dp, FitColors.Accent, CircleShape)
                DayState.PLANNED -> Modifier.border(2.dp, FitColors.Ring, CircleShape)
                DayState.MISSED, DayState.SKIPPED -> Modifier.dashedRing()
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (state == DayState.DONE) Icon(FitIcons.Check, null, Modifier.size(size * 0.6f), tint = FitColors.OnAccent)
        if (state == DayState.OTHER) Icon(FitIcons.Check, null, Modifier.size(size * 0.6f), tint = FitColors.White)
    }
}

/** A day of a week or a month: its [text] in a circle that says how it went, or bare when there is nothing to say. */
@Composable
fun DayCircle(text: String, state: DayState?, modifier: Modifier = Modifier, size: Dp = 40.dp, muted: Boolean = false) {
    Box(
        modifier.size(size).then(
            when (state) {
                DayState.DONE -> Modifier.background(FitColors.Done, CircleShape)
                DayState.OTHER -> Modifier.background(FitColors.Bar, CircleShape)
                DayState.TODAY -> Modifier.border(2.dp, FitColors.Accent, CircleShape)
                DayState.PLANNED -> Modifier.border(2.dp, FitColors.Field, CircleShape)
                DayState.MISSED, DayState.SKIPPED -> Modifier.dashedRing()
                null -> Modifier
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = when {
                state == DayState.DONE -> FitColors.OnAccent
                state == DayState.TODAY -> FitColors.Accent
                state == DayState.MISSED || state == DayState.SKIPPED || muted -> FitColors.Muted
                else -> FitColors.White
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Honest empty state: says what will appear here and how to get it, without
 * pretending a feature exists.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(72.dp).background(FitColors.Raised, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = FitColors.White, modifier = Modifier.size(30.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

/**
 * Something the app has to say. What went wrong has an orange mark before it. [tag] is for UI tests; [onDismiss], with
 * [dismissLabel] for screen readers, puts a cross at its end.
 */
@Composable
fun MessageBanner(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    tag: String? = null,
    dismissLabel: String = "",
    onDismiss: (() -> Unit)? = null,
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = FitColors.Raised, contentColor = FitColors.White) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                // One element for screen readers (and UI tests), announced when it appears or changes. Its text is set on
                // the element itself: iOS does not take the text of a merged child, so VoiceOver read nothing for that.
                Modifier.weight(1f).then(if (tag != null) Modifier.testTag(tag) else Modifier).clearAndSetSemantics {
                    this.text = AnnotatedString(text)
                    liveRegion = LiveRegionMode.Polite
                }.heightIn(min = 48.dp).padding(start = 16.dp, end = if (onDismiss != null) 4.dp else 16.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isError) Box(Modifier.size(8.dp).background(FitColors.Accent, CircleShape))
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            if (onDismiss != null) RoundButton(FitIcons.Close, dismissLabel, onDismiss, container = Color.Transparent)
        }
    }
}

/** A small remark: where a number comes from, what something means. */
@Composable
fun SmallNote(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = FitColors.Muted, textAlign = align)
}

/** A ring of dashes: something that was planned and didn't happen. */
internal fun Modifier.dashedRing(color: Color = FitColors.Ring) = drawBehind {
    val width = 2.dp.toPx()
    drawCircle(
        color,
        radius = (size.minDimension - width) / 2,
        style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}
