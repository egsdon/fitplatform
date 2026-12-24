package io.fitplatform.shared.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitSwitchRow
import io.fitplatform.designsystem.RoundButton
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.domain.RunCue
import io.fitplatform.domain.Strap
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.plus.PlusBook
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.ghost_waits
import io.fitplatform.shared.resources.live_row
import io.fitplatform.shared.resources.live_row_text
import io.fitplatform.shared.resources.record_auto
import io.fitplatform.shared.resources.record_cue_buzz
import io.fitplatform.shared.resources.record_cue_hype
import io.fitplatform.shared.resources.record_cue_hype_line
import io.fitplatform.shared.resources.record_cue_km
import io.fitplatform.shared.resources.record_cue_mile
import io.fitplatform.shared.resources.record_cue_off
import io.fitplatform.shared.resources.record_cue_voice
import io.fitplatform.shared.resources.record_cue_voice_line
import io.fitplatform.shared.resources.record_faster
import io.fitplatform.shared.resources.record_good
import io.fitplatform.shared.resources.record_left
import io.fitplatform.shared.resources.record_next
import io.fitplatform.shared.resources.record_options
import io.fitplatform.shared.resources.record_slower
import io.fitplatform.shared.resources.record_strap
import io.fitplatform.shared.resources.record_strap_forget
import io.fitplatform.shared.resources.record_strap_looking
import io.fitplatform.shared.resources.record_strap_none
import io.fitplatform.shared.resources.record_strap_off
import io.fitplatform.shared.resources.record_strap_refused
import io.fitplatform.shared.resources.record_strap_title
import io.fitplatform.shared.resources.record_strap_waiting
import io.fitplatform.shared.resources.record_then
import io.fitplatform.shared.resources.record_workout
import io.fitplatform.shared.resources.record_workout_done
import io.fitplatform.shared.resources.record_workout_none
import io.fitplatform.shared.resources.value_bpm
import io.fitplatform.shared.resources.way_back
import io.fitplatform.shared.resources.way_done
import io.fitplatform.shared.resources.way_find
import io.fitplatform.shared.resources.way_left
import io.fitplatform.shared.resources.way_off
import io.fitplatform.shared.resources.way_remove
import io.fitplatform.shared.resources.way_right
import io.fitplatform.shared.resources.way_straight
import io.fitplatform.shared.resources.way_title
import io.fitplatform.shared.safety.SafetyLinkRow
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private enum class Choice { CUE, STRAP }

/** What this run follows, when there is something: a route or a friend, today's workout, and the strap in use. */
@Composable
internal fun RecordToday(vm: RecordViewModel, s: RecordState, units: UnitSystem, pulse: StrapState) {
    val workouts by vm.workouts.collectAsStateWithLifecycle()
    val strap by vm.strap.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    val fits = workouts.filter { it.sport == s.sport }
    val rows = listOfNotNull<@Composable () -> Unit>(
        s.way?.let { way ->
            {
                FitRow(
                    s.race?.let { RaceTalk.title(it.name).resolve() } ?: stringResource(Res.string.way_title), Modifier.testTag(TestTags.RECORD_WAY),
                    remark = s.race?.let { stringResource(Res.string.ghost_waits) }, value = ActivityFormat.distanceShort(way.lengthM, units).resolve(),
                    trailing = { RoundButton(FitIcons.Close, stringResource(Res.string.way_remove), vm::dropWay, container = FitColors.Raised) },
                )
            }
        },
        if (fits.isEmpty()) null else {
            { FitRow(stringResource(Res.string.record_workout), Modifier.testTag(TestTags.RECORD_WORKOUT), value = s.guide?.definition?.name ?: stringResource(Res.string.record_workout_none), onClick = { picking = true }) }
        },
        strap?.takeIf { pulse.connected }?.let { { FitRow(stringResource(Res.string.record_strap), value = strapValue(it, pulse)) } },
    )
    if (rows.isNotEmpty()) RowsCard(rows)
    if (picking) FitSheet(stringResource(Res.string.record_workout), onDismiss = { picking = false }) { sheet ->
        RowsCard(
            fits.map { w -> @Composable { FitRow(w.name, titleColor = if (w == s.guide?.definition) FitColors.Accent else FitColors.White, onClick = { vm.follow(w); sheet.close() }) } } +
                @Composable { FitRow(stringResource(Res.string.record_workout_none), titleColor = if (s.guide == null) FitColors.Accent else FitColors.White, onClick = { vm.follow(null); sheet.close() }) },
        )
    }
}

@Composable
private fun strapValue(mine: Strap?, pulse: StrapState): String = when {
    mine == null -> stringResource(Res.string.record_strap_none)
    pulse.bluetoothOff -> stringResource(Res.string.record_strap_waiting)
    pulse.bpm != null -> stringResource(Res.string.value_bpm, pulse.bpm.toString())
    pulse.connected -> mine.name
    else -> stringResource(Res.string.record_strap_waiting)
}

/** What stays as it was picked, run after run. */
@Composable
internal fun RecordOptions(vm: RecordViewModel, units: UnitSystem, pulse: StrapState, onDismiss: () -> Unit) {
    val cue by vm.cue.collectAsStateWithLifecycle()
    val strap by vm.strap.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val autoPause by vm.autoPause.collectAsStateWithLifecycle()
    val plus = koinInject<PlusBook>()
    var open by remember { mutableStateOf<Choice?>(null) }
    var refused by remember { mutableStateOf(false) }
    val bluetooth = rememberStrapAccess { ok ->
        refused = !ok
        open = Choice.STRAP
    }
    val each = stringResource(if (units == UnitSystem.IMPERIAL) Res.string.record_cue_mile else Res.string.record_cue_km)
    FitSheet(stringResource(Res.string.record_options), onDismiss) {
        RowsCard(
            listOf(
                { FitRow(each, Modifier.testTag(TestTags.RECORD_CUE), value = stringResource(cueName(cue)), onClick = { open = Choice.CUE }) },
                { FitSwitchRow(stringResource(Res.string.record_auto), autoPause, vm::pauseByItself, Modifier.testTag(TestTags.RECORD_AUTO)) },
                { FitRow(stringResource(Res.string.record_strap), Modifier.testTag(TestTags.RECORD_STRAP), value = strapValue(strap, pulse), onClick = bluetooth.ask) },
            ),
        )
        RowsCard(
            listOf(
                {
                    FitSwitchRow(
                        stringResource(Res.string.live_row), live, { on -> if (on) plus.need { vm.showLive(true) } else vm.showLive(false) },
                        Modifier.testTag(TestTags.RECORD_LIVE), stringResource(Res.string.live_row_text),
                    )
                },
                { SafetyLinkRow() },
            ),
            Modifier.padding(top = 12.dp),
        )
    }
    when (open) {
        Choice.CUE -> FitSheet(each, onDismiss = { open = null }) {
            RowsCard(
                // Stays open: each says how it sounds.
                RunCue.entries.map { c ->
                    @Composable {
                        FitRow(
                            stringResource(cueName(c)), Modifier.testTag(TestTags.RECORD_CUE + c.name), remark = cueLine(c)?.let { stringResource(it) },
                            titleColor = if (c == cue) FitColors.Accent else FitColors.White, onClick = { vm.choose(c) },
                        )
                    }
                },
            )
        }
        Choice.STRAP -> FitSheet(stringResource(Res.string.record_strap_title), onDismiss = { open = null }) { sheet ->
            DisposableEffect(refused) {
                if (!refused) vm.lookForStraps()
                onDispose { vm.stopLooking() }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SmallNote(stringResource(if (refused) Res.string.record_strap_refused else if (pulse.bluetoothOff) Res.string.record_strap_off else Res.string.record_strap_looking))
                if (pulse.found.isNotEmpty()) RowsCard(pulse.found.map { f -> @Composable { FitRow(f.name, onClick = { vm.use(f); sheet.close() }) } })
                if (strap != null) FitSecondaryButton(stringResource(Res.string.record_strap_forget), { vm.use(null); sheet.close() }, Modifier.fillMaxWidth())
            }
        }
        null -> Unit
    }
}

private fun cueName(cue: RunCue) = when (cue) {
    RunCue.HYPE -> Res.string.record_cue_hype
    RunCue.VOICE -> Res.string.record_cue_voice
    RunCue.BUZZ -> Res.string.record_cue_buzz
    RunCue.OFF -> Res.string.record_cue_off
}

private fun cueLine(cue: RunCue) = when (cue) {
    RunCue.HYPE -> Res.string.record_cue_hype_line
    RunCue.VOICE -> Res.string.record_cue_voice_line
    else -> null
}

/** How far ahead of the friend you are, or behind. */
@Composable
internal fun RaceCard(r: RaceState) {
    val front = (r.aheadS ?: 0.0) >= 0
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.RECORD_RACE)) {
        Text(RaceTalk.line(r).resolve(), style = MaterialTheme.typography.titleLarge, color = if (front) FitColors.Accent else FitColors.White)
        if (!r.done && r.aheadS != null) Text(RaceTalk.title(r.name).resolve(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
    }
}

/** The next turn and how far to it, and what is left of the route. */
@Composable
internal fun WayCard(w: WayState, units: UnitSystem) {
    val next = w.next
    val to = w.toNextM
    val title = when {
        w.done -> uiText(Res.string.way_done)
        w.off -> uiText(Res.string.way_off)
        w.alongM == null -> uiText(Res.string.way_find)
        next == null || to == null -> uiText(Res.string.way_straight)
        else -> uiText(when (next.turn) { Turn.LEFT -> Res.string.way_left; Turn.RIGHT -> Res.string.way_right; Turn.BACK -> Res.string.way_back }, WayWords.far(to, units))
    }
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.RECORD_WAY)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (w.alongM != null && !w.off && !w.done) {
                Icon(
                    when (next?.turn) { null -> FitIcons.Straight; Turn.BACK -> FitIcons.TurnBack; else -> FitIcons.TurnRight }, null,
                    Modifier.size(36.dp).graphicsLayer { scaleX = if (next?.turn == Turn.LEFT) -1f else 1f }, tint = FitColors.Accent,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(title.resolve(), style = MaterialTheme.typography.titleLarge, color = if (w.off) FitColors.Accent else FitColors.White)
                if (w.alongM != null && !w.done) Text(uiText(Res.string.record_left, WayWords.far(w.leftM, units)).resolve(), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            }
        }
    }
}

/** The step one is in: what is left of it, how it goes against its target, and what comes then. */
@Composable
internal fun GuideCard(g: Guide, s: RecordState, units: UnitSystem, bpm: Int?, zones: List<HeartRateZoneDto>, timer: () -> Long, onNext: () -> Unit) {
    val step = g.now
    FitCard(Modifier.fillMaxWidth().testTag(TestTags.RECORD_GUIDE)) {
        if (step == null) {
            Text(stringResource(Res.string.record_workout_done), style = MaterialTheme.typography.titleLarge)
            return@FitCard
        }
        val sport = g.definition.sport
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(listOf(uiText(WorkoutWords.purpose(step, sport)), left(g, s, units, timer) ?: WorkoutWords.length(step.duration)).joinedBy(", ").resolve(), style = MaterialTheme.typography.titleLarge)
                val target = WorkoutWords.target(step.target, sport, units)?.let { if (step.target is StepTarget.Pace) listOf(it, WorkoutWords.paceUnit(sport, units)).joinedBy(" ") else it }
                if (target != null) Text(target.resolve().replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted)
            }
            val how = if (s.phase == RecordPhase.RUNNING) effort(step.target, s.speedMps, bpm, zones) else null
            if (how != null) {
                Text(
                    stringResource(when (how) { Effort.FASTER -> Res.string.record_faster; Effort.SLOWER -> Res.string.record_slower; Effort.GOOD -> Res.string.record_good }),
                    style = MaterialTheme.typography.titleLarge, color = if (how == Effort.GOOD) FitColors.White else FitColors.Accent,
                )
            } else if (s.phase == RecordPhase.RUNNING && !g.endsItself(bpm != null)) {
                FitSecondaryButton(stringResource(Res.string.record_next), onNext, Modifier.testTag(TestTags.RECORD_NEXT), container = FitColors.Top)
            }
        }
        g.next?.let { n ->
            val then = listOf(uiText(WorkoutWords.purpose(n, sport)), WorkoutWords.length(n.duration)).joinedBy(", ")
            Text(uiText(Res.string.record_then, then).resolve(), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
        }
    }
}

/** "0:42 left", "350 m left"; the seconds move here only. */
@Composable
private fun left(g: Guide, s: RecordState, units: UnitSystem, timer: () -> Long): UiText? {
    var ms by remember { mutableLongStateOf(timer()) }
    LaunchedEffect(s.runningSince, g.step) {
        while (true) {
            ms = timer()
            if (s.runningSince == null || g.secondsLeft(ms) == null) break
            delay((1000 - (ms - g.fromTimerMs).mod(1000L)).milliseconds)
        }
    }
    g.secondsLeft(ms)?.let { return uiText(Res.string.record_left, UiText.Plain(Units.formatDuration(it.toDouble()))) }
    return g.metersLeft(s.distanceM)?.let { m -> uiText(Res.string.record_left, UiText.Plain(io.fitplatform.contracts.workout.WorkoutText.distance(if (m >= 100) m / 10 * 10 else m))) }
}
