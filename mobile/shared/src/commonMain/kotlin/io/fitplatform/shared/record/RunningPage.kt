package io.fitplatform.shared.record

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.HeartRateZoneDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.MapColors
import io.fitplatform.designsystem.Road
import io.fitplatform.designsystem.RoadLight
import io.fitplatform.designsystem.RoadStone
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.SkyHills
import io.fitplatform.designsystem.SkyScene
import io.fitplatform.designsystem.TopPill
import io.fitplatform.designsystem.TownColors
import io.fitplatform.designsystem.signType
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.activities.LiveRunMap
import io.fitplatform.shared.activities.RouteGeometry
import io.fitplatform.shared.activities.decodePolyline
import io.fitplatform.shared.calendar.DistancePicker
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.record_auto_paused
import io.fitplatform.shared.resources.record_average
import io.fitplatform.shared.resources.record_discard
import io.fitplatform.shared.resources.record_finding
import io.fitplatform.shared.resources.record_finish
import io.fitplatform.shared.resources.record_heart
import io.fitplatform.shared.resources.record_lock
import io.fitplatform.shared.resources.record_now
import io.fitplatform.shared.resources.record_pause
import io.fitplatform.shared.resources.record_paused
import io.fitplatform.shared.resources.record_resume
import io.fitplatform.shared.resources.record_show_map
import io.fitplatform.shared.resources.record_show_road
import io.fitplatform.shared.resources.record_stay
import io.fitplatform.shared.resources.record_time
import io.fitplatform.shared.resources.record_unlock
import io.fitplatform.shared.resources.treadmill_how_far
import io.fitplatform.shared.resources.treadmill_save
import io.fitplatform.shared.resources.treadmill_save_none
import io.fitplatform.shared.streets.AreaPill
import io.fitplatform.shared.streets.TerritoryState
import io.fitplatform.shared.ui.BackButton
import io.fitplatform.shared.ui.TestTags
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** A recording under way: how far, how fast, and the road ahead with what comes next on it; or the map in the road's place. */
@Composable
internal fun RunningPage(s: RecordState, units: UnitSystem, bpm: Int?, zones: List<HeartRateZoneDto>, board: TerritoryState?, vm: RecordViewModel, onBack: () -> Unit, onDiscard: () -> Unit) {
    var map by rememberSaveable { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var asks by rememberSaveable { mutableStateOf(false) }
    // On a treadmill the phone stands before one's eyes.
    val awake = if (s.indoor && s.phase == RecordPhase.RUNNING) Modifier.keepScreenOn() else Modifier
    Box(Modifier.fillMaxSize().background(FitColors.Ground).then(awake)) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            val words: @Composable ColumnScope.() -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    BackButton(onBack)
                    when {
                        s.phase == RecordPhase.PAUSED && !s.saving -> TopPill(stringResource(if (s.auto) Res.string.record_auto_paused else Res.string.record_paused))
                        !s.found && !s.saving && !s.indoor -> TopPill(stringResource(Res.string.record_finding))
                        map -> s.here?.let { at -> board?.let { b -> remember(b, at) { b.at(at.first, at.second) }?.let { AreaPill(it.area, b) } } }
                    }
                }
                Numbers(s, units, bpm, vm::timerMs)
                s.cheer?.let { Text(LiveTalk.line(it).resolve(), Modifier.padding(top = 10.dp).testTag(TestTags.LIVE_CHEER), style = MaterialTheme.typography.titleLarge, color = FitColors.Accent) }
            }
            val signs: @Composable ColumnScope.() -> Unit = {
                s.race?.let { RaceSign(it) }
                s.way?.takeIf { s.race == null || !it.done }?.let { WaySign(it, units) }
                s.guide?.let { GuideSign(it, s, units, bpm, zones, vm::timerMs, vm::nextStep) }
            }
            if (map) OnMap(s, board, Modifier.weight(1f), words, signs) else OnRoad(s, units, Modifier.weight(1f), words, signs)
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = SIDE, vertical = 14.dp).widthIn(max = WIDEST),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Buttons(s, vm, map, onMap = { map = !map }, onLock = { locked = true }, onFinish = { if (s.indoor) asks = true else vm.finish() }, onDiscard)
            }
        }
        if (locked) Locked(s) { locked = false }
    }
    if (asks) TreadmillSaid(s.sport, units, { asks = false }, vm::finish)
}

/** At the end of a treadmill run: only the treadmill knows how far it was. */
@Composable
private fun TreadmillSaid(sport: Sport, units: UnitSystem, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var meters by rememberSaveable { mutableStateOf(0) }
    val words = if (meters > 0) stringResource(Res.string.treadmill_save, ActivityFormat.distanceShort(meters.toDouble(), units).resolve()) else stringResource(Res.string.treadmill_save_none)
    FitSheet(
        stringResource(Res.string.treadmill_how_far), onDismiss, draggable = false,
        buttons = { sheet -> FitPrimaryButton(words, { sheet.close { onSave(meters.toDouble()) } }, Modifier.weight(1f).testTag(TestTags.TREADMILL_SAVE)) },
    ) { DistancePicker(meters, sport, units) { meters = it } }
}

private val SIDE = 18.dp
private val WIDEST = 560.dp

/** The sky with the numbers on it, the road under it, and the signs over the road's foot. All of it scrolls when large text needs more room. */
@Composable
private fun OnRoad(s: RecordState, units: UnitSystem, modifier: Modifier, words: @Composable ColumnScope.() -> Unit, signs: @Composable ColumnScope.() -> Unit) {
    val ahead = RoadAhead.of(s, units)
    val bend by animateFloatAsState(ahead.bend, tween(700), label = "bend")
    val rival = TownColors.Others[0]
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val high = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Layout(
                content = {
                    // Still: the road is what moves here.
                    SkyScene(RoadHills, Modifier.fillMaxSize(), living = false, wordsDownTo = 40.dp)
                    Road(ahead.speed, Modifier.fillMaxSize(), bend, ahead.stone?.let { RoadStone("$it", ahead.stoneIn) }, ahead.rivalIn?.let { RoadLight(it, rival) })
                    Words(words)
                    Signs(signs)
                },
            ) { (sky, road, top, foot), constraints ->
                val w = constraints.maxWidth
                val across = Constraints(minWidth = w, maxWidth = w)
                val t = top.measure(across)
                val f = foot.measure(across)
                // The horizon lies under the numbers, however large they are.
                val horizon = maxOf((high * HORIZON).roundToPx(), t.height + HILLS.roundToPx())
                val all = maxOf(high.roundToPx(), horizon + f.height + LEAST_ROAD.roundToPx())
                val up = sky.measure(Constraints.fixed(w, horizon))
                val down = road.measure(Constraints.fixed(w, all - horizon))
                layout(w, all) {
                    up.place(0, 0)
                    down.place(0, horizon)
                    t.place(0, 0)
                    f.place(0, all - f.height)
                }
            }
        }
    }
}

private const val HORIZON = 0.47f
private val HILLS = 64.dp
private val LEAST_ROAD = 90.dp

/** Low ones, so that the numbers have the sky to themselves. */
internal val RoadHills = SkyHills.plain(0.42f).let { h -> h.copy(near = { _, _ -> 1f }, mid = { x, w -> h.mid.at(x, w) * 0.8f }) }

/** The map between the numbers and the buttons, with the signs on it. */
@Composable
private fun OnMap(s: RecordState, board: TerritoryState?, modifier: Modifier, words: @Composable ColumnScope.() -> Unit, signs: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Words(words)
        Box(Modifier.weight(1f).fillMaxWidth().background(MapColors.Block)) {
            RecordMap(s, board, Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.BottomCenter)) { Signs(signs) }
        }
    }
}

/** Until the phone knows better: roughly here, or else your town. */
@Composable
internal fun RecordMap(s: RecordState, board: TerritoryState?, modifier: Modifier, /** Only the map, not whose each part of town is. */ plain: Boolean = false) {
    val here = s.here ?: s.near ?: remember(board) { board?.bounds?.let { (it.south + it.north) / 2 to (it.west + it.east) / 2 } } ?: return
    LiveRunMap(
        remember(s.route) { RouteGeometry.of(s.route) }, here, s.here != null, modifier, board = board.takeIf { !plain && s.sport == Sport.RUNNING },
        way = remember(s.way?.line) { s.way?.let { RouteGeometry.of(decodePolyline(it.line)) } }, other = s.race?.at?.takeIf { s.race.done == false },
    )
}

@Composable
private fun Words(words: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    Column(
        Modifier.widthIn(max = WIDEST + SIDE * 2).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = SIDE, end = SIDE, top = 10.dp, bottom = 14.dp),
        content = words,
    )
}

@Composable
private fun Signs(signs: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
    Column(Modifier.widthIn(max = WIDEST).fillMaxWidth().padding(horizontal = SIDE).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = signs)
}

/** How far, as large as fits, and under it the pace, the time, and the pulse or the average pace. */
@Composable
internal fun Numbers(s: RecordState, units: UnitSystem, bpm: Int?, timer: () -> Long, /** Whether it still goes on. */ now: Boolean = true) {
    // The seconds move here only, so the road and the rest aren't put together with them.
    var ms by remember { mutableLongStateOf(timer()) }
    LaunchedEffect(s.runningSince, s.timerMs) {
        while (true) {
            ms = timer()
            if (s.runningSince == null) break
            delay((1000 - ms % 1000).milliseconds)
        }
    }
    if (s.indoor && s.distanceM <= 0) {
        val time = ActivityFormat.duration((ms / 1000).toDouble()).orEmpty()
        Large(time, null, time)
        if (bpm != null) Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { Small("$bpm", stringResource(Res.string.record_heart)) }
        return
    }
    Distance(s.distanceM, units)
    val average = if (ms > 0 && s.distanceM >= MIN_FOR_AVERAGE_M) s.distanceM * 1000 / ms else null
    val unit = ActivityFormat.paceOrSpeedUnit(s.sport, units).resolve()
    @Composable
    fun speed(mps: Double?) = ActivityFormat.paceOrSpeedNumber(s.sport, mps, units)?.resolve() ?: "–"
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (now) Small(speed(s.speedMps), stringResource(Res.string.record_now, unit))
        Small(ActivityFormat.duration((ms / 1000).toDouble()).orEmpty(), stringResource(Res.string.record_time))
        if (bpm != null) Small("$bpm", stringResource(Res.string.record_heart)) else Small(speed(average), stringResource(Res.string.record_average, unit))
    }
}

/** "3.42 km" with the number as large as the page is wide. */
@Composable
internal fun Distance(meters: Double, units: UnitSystem) {
    val each = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    val number = ((meters / each) * 100).toLong().let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}" }
    val whole = ActivityFormat.distanceUnit(UiText.Number(number), units).resolve()
    // What the words around the number are, in the reader's language: "km".
    val unit = whole.replace(Regex("[0-9.,\u00a0\u202f]+"), "").trim()
    Large(whole.removeSuffix(unit).trim(), unit, whole)
}

/** The number the page is about. [spoken]: how a screen reader says it. */
@Composable
private fun Large(shown: String, unit: String?, spoken: String) {
    val style = signType().number
    // It is large already: it doesn't grow with the phone's text size.
    val most = with(LocalDensity.current) { LARGEST.toSp() }
    Row(Modifier.fillMaxWidth().testTag(TestTags.RECORD_DISTANCE).clearAndSetSemantics { text = AnnotatedString(spoken) }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            shown, Modifier.weight(1f, fill = false).alignByBaseline(), style.copy(color = FitColors.White, fontSize = most, lineHeight = most), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 40.sp.coerceAtMost(most), maxFontSize = most, stepSize = 2.sp),
        )
        if (unit != null) Text(unit, Modifier.alignByBaseline(), style = style.copy(fontSize = 28.sp, lineHeight = 32.sp), color = FitColors.White, maxLines = 1)
    }
}

private fun TextUnit.coerceAtMost(other: TextUnit) = if (value > other.value) other else this
private val LARGEST: Dp = 116.dp

@Composable
private fun RowScope.Small(value: String, label: String) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) {
        Text(value, style = signType().number.copy(fontSize = 28.sp, lineHeight = 32.sp), color = FitColors.White, maxLines = 1, softWrap = false)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = FitColors.OnSky)
    }
}

@Composable
private fun Buttons(s: RecordState, vm: RecordViewModel, map: Boolean, onMap: () -> Unit, onLock: () -> Unit, onFinish: () -> Unit, onDiscard: () -> Unit) {
    val swap: @Composable () -> Unit = {
        if (!s.indoor) RoundButton(
            if (map) FitIcons.Road else FitIcons.Map, stringResource(if (map) Res.string.record_show_road else Res.string.record_show_map), onMap,
            Modifier.size(56.dp).testTag(TestTags.RECORD_MAP), container = FitColors.Raised,
        )
    }
    if (s.phase == RecordPhase.RUNNING) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(FitIcons.Lock, stringResource(Res.string.record_lock), onLock, Modifier.size(56.dp).testTag(TestTags.RECORD_LOCK), container = FitColors.Raised)
            PauseButton(vm::pause, Modifier.weight(1f))
            swap()
        }
        return
    }
    // Nothing measured, nothing to keep.
    val worth = s.distanceM > 0 || s.indoor
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (s.auto) FitSecondaryButton(stringResource(Res.string.record_stay), vm::pause, Modifier.weight(1f).testTag(TestTags.RECORD_PAUSE), enabled = !s.saving)
        else FitSecondaryButton(stringResource(Res.string.record_resume), vm::resume, Modifier.weight(1f).testTag(TestTags.RECORD_RESUME), enabled = !s.saving)
        FitPrimaryButton(stringResource(Res.string.record_finish), onFinish, Modifier.weight(1f).testTag(TestTags.RECORD_FINISH), enabled = worth || s.saving, loading = s.saving)
        swap()
    }
    if (!s.saving) TextButton(onDiscard, Modifier.fillMaxWidth().testTag(TestTags.RECORD_DISCARD)) { Text(stringResource(Res.string.record_discard), color = FitColors.Muted) }
}

/** The largest button there is: found without looking for it. */
@Composable
private fun PauseButton(onClick: () -> Unit, modifier: Modifier) =
    Surface(onClick, modifier.heightIn(min = 76.dp).testTag(TestTags.RECORD_PAUSE), shape = CircleShape, color = FitColors.White, contentColor = TownColors.Ink) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) { Text(stringResource(Res.string.record_pause), style = MaterialTheme.typography.titleLarge, maxLines = 1) }
    }

/** Takes every touch, so that a pocket or the rain presses nothing, until its button is held. */
@Composable
private fun Locked(s: RecordState, onUnlock: () -> Unit) {
    val text = stringResource(Res.string.record_unlock)
    // Being there is enough to keep touches off what it covers; taking them as well would end the hold.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { }) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(FitColors.Ground)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = SIDE, vertical = 14.dp)
                // As high as what it covers.
                .heightIn(min = if (s.phase == RecordPhase.RUNNING) 76.dp else 124.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.widthIn(max = WIDEST).fillMaxWidth().clip(CircleShape).background(FitColors.Raised).heightIn(min = 76.dp).testTag(TestTags.RECORD_UNLOCK)
                    .semantics(mergeDescendants = true) { role = Role.Button; onClick { onUnlock(); true } }
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { onUnlock() }) }.padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(FitIcons.Lock, null, Modifier.size(24.dp), tint = FitColors.White)
                Text(text, style = MaterialTheme.typography.titleMedium, color = FitColors.White)
            }
        }
    }
}

/** Before that, an average says nothing. */
private const val MIN_FOR_AVERAGE_M = 100.0
