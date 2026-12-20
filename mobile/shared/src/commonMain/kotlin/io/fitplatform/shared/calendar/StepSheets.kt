package io.fitplatform.shared.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.PickTile
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.TileGrid
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.editor_give_or_take
import io.fitplatform.shared.resources.editor_lap_button_note
import io.fitplatform.shared.resources.editor_zone_n
import io.fitplatform.shared.resources.editor_zones_note
import io.fitplatform.shared.resources.pace_10k
import io.fitplatform.shared.resources.pace_5k
import io.fitplatform.shared.resources.pace_half
import io.fitplatform.shared.resources.pace_marathon
import io.fitplatform.shared.resources.pick_exact
import io.fitplatform.shared.resources.pick_for_each
import io.fitplatform.shared.resources.pick_no_target
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.pick_use_heart_rate
import io.fitplatform.shared.resources.pick_use_lap
import io.fitplatform.shared.resources.pick_use_pace
import io.fitplatform.shared.resources.pick_use_zone
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.resources.unit_hours_short
import io.fitplatform.shared.resources.unit_kilometers_short
import io.fitplatform.shared.resources.unit_meters_short
import io.fitplatform.shared.resources.unit_miles_short
import io.fitplatform.shared.resources.unit_minutes_short
import io.fitplatform.shared.resources.unit_seconds_short
import io.fitplatform.shared.resources.value_seconds
import io.fitplatform.shared.resources.wheel_from
import io.fitplatform.shared.resources.wheel_hours
import io.fitplatform.shared.resources.wheel_hundredths
import io.fitplatform.shared.resources.wheel_kilometers
import io.fitplatform.shared.resources.wheel_meters
import io.fitplatform.shared.resources.wheel_miles
import io.fitplatform.shared.resources.wheel_minutes
import io.fitplatform.shared.resources.wheel_reps
import io.fitplatform.shared.resources.wheel_seconds
import io.fitplatform.shared.resources.wheel_to
import io.fitplatform.shared.resources.zone_1
import io.fitplatform.shared.resources.zone_2
import io.fitplatform.shared.resources.zone_3
import io.fitplatform.shared.resources.zone_4
import io.fitplatform.shared.resources.zone_5
import io.fitplatform.shared.ui.TestTags
import io.fitplatform.shared.uiText
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** [range] in steps of [step], with [others] put in where they belong: a value that is already set stays exactly that. */
internal fun wheelValues(range: IntRange, step: Int, vararg others: Int): List<Int> =
    ((range step step) + others.filter { it >= 0 }).distinct().sorted()

private fun two(v: Int) = v.toString().padStart(2, '0')

/** Hours, minutes and seconds on wheels; seconds in steps of five, or [everySecond]. [value] is in seconds. */
@Composable
internal fun TimeWheels(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, maxHours: Int = 11, exact: Int = value, everySecond: Boolean = false) {
    val h = value / 3600
    val m = value % 3600 / 60
    val s = value % 60
    val hours = remember { (0..maxHours).toList() }
    val minutes = remember { (0..59).toList() }
    // A time that isn't a multiple of five seconds keeps its own place on the wheel.
    val seconds = if (everySecond) minutes else remember(exact) { wheelValues(0..55, 5, exact % 60) }
    FitWheels(
        listOf(
            WheelColumn(stringResource(Res.string.wheel_hours), hours.map { "$it" }, hours.indexOf(h).coerceAtLeast(0), stringResource(Res.string.unit_hours_short), 44.dp) {
                onChange(hours[it] * 3600 + m * 60 + s)
            },
            WheelColumn(stringResource(Res.string.wheel_minutes), minutes.map(::two), m, stringResource(Res.string.unit_minutes_short), 48.dp) { onChange(h * 3600 + minutes[it] * 60 + s) },
            WheelColumn(stringResource(Res.string.wheel_seconds), seconds.map(::two), seconds.indexOf(s).coerceAtLeast(0), stringResource(Res.string.unit_seconds_short), 48.dp) {
                onChange(h * 3600 + m * 60 + seconds[it])
            },
        ),
        modifier,
    )
}

/** How long a step is: a distance, a time, until the lap button, or reps. Hands back the kind and its text for the form. */
@Composable
internal fun DurationSheet(step: StepDraft, sport: Sport, units: UnitSystem, onUse: (DurationKind, String) -> Unit, onDismiss: () -> Unit) {
    val kinds = listOf(DurationKind.DISTANCE, DurationKind.TIME, DurationKind.LAP_BUTTON, DurationKind.REPS).filter { it in WorkoutDrafts.durationKinds(sport, step.durationKind) }
    var kind by remember { mutableStateOf(step.durationKind) }
    var meters by remember { mutableIntStateOf(step.takeIf { it.durationKind == DurationKind.DISTANCE }?.let { WorkoutDrafts.parseDistance(it.duration, units) } ?: if (units == UnitSystem.IMPERIAL) 1609 else 1000) }
    var seconds by remember { mutableIntStateOf(step.takeIf { it.durationKind == DurationKind.TIME }?.let { TrainingFormat.parseTime(it.duration) } ?: 600) }
    var reps by remember { mutableIntStateOf(step.takeIf { it.durationKind == DurationKind.REPS }?.duration?.trim()?.toIntOrNull() ?: 10) }
    val duration = when (kind) {
        DurationKind.DISTANCE -> StepDuration.Distance(meters)
        DurationKind.TIME -> StepDuration.Time(seconds)
        DurationKind.REPS -> StepDuration.Reps(reps)
        DurationKind.LAP_BUTTON -> StepDuration.LapButton
    }
    val words = if (kind == DurationKind.DISTANCE) distanceWords(meters, units) else WorkoutWords.length(duration)
    FitSheet(
        title = words.resolve().replaceFirstChar { it.uppercase() },
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(
                if (kind == DurationKind.LAP_BUTTON) stringResource(Res.string.pick_use_lap) else stringResource(Res.string.pick_use, words.resolve()),
                {
                    sheet.close {
                        onUse(
                            kind,
                            when (kind) {
                                DurationKind.DISTANCE -> WorkoutDrafts.distanceText(meters, units)
                                DurationKind.TIME -> TrainingFormat.clock(seconds)
                                DurationKind.REPS -> reps.toString()
                                DurationKind.LAP_BUTTON -> ""
                            },
                        )
                    }
                },
                Modifier.weight(1f).testTag(TestTags.PICK_USE),
                enabled = when (kind) {
                    DurationKind.DISTANCE -> meters > 0
                    DurationKind.TIME -> seconds > 0
                    else -> true
                },
            )
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) {
        FitSegments(kinds.map { it to stringResource(it.label) }, kind, { kind = it }, container = FitColors.Field)
        when (kind) {
            DurationKind.DISTANCE -> DistancePicker(meters, sport, units) { meters = it }
            DurationKind.TIME -> {
                Tiles(listOf(30, 60, 120, 300, 600, 1200, 1800, 2700), seconds, { WorkoutWords.length(StepDuration.Time(it)) }) { seconds = it }
                TimeWheels(seconds, { seconds = it }, Modifier.padding(top = 14.dp), exact = remember { seconds })
            }
            DurationKind.REPS -> {
                Tiles(listOf(5, 8, 10, 12, 15, 20, 25, 30), reps, { UiText.Plain("$it") }) { reps = it }
                val values = remember { wheelValues(1..100, 1, reps) }
                FitWheels(listOf(WheelColumn(stringResource(Res.string.wheel_reps), values.map { "$it" }, values.indexOf(reps).coerceAtLeast(0)) { reps = values[it] }), Modifier.padding(top = 14.dp))
            }
            DurationKind.LAP_BUTTON -> Text(
                stringResource(Res.string.editor_lap_button_note), Modifier.padding(vertical = 20.dp),
                style = MaterialTheme.typography.bodyLarge, color = FitColors.Muted,
            )
        }
    }
}

/** "800 m", "1.5 km", "0.25 mi". */
private fun distanceWords(meters: Int, units: UnitSystem): UiText =
    if (units == UnitSystem.IMPERIAL) {
        UiText.Joined(listOf(UiText.Number(WorkoutDrafts.distanceText(meters, units)), uiText(Res.string.unit_miles_short)))
    } else {
        WorkoutWords.length(StepDuration.Distance(meters))
    }

@Composable
private fun DistancePicker(meters: Int, sport: Sport, units: UnitSystem, onChange: (Int) -> Unit) {
    if (units == UnitSystem.IMPERIAL) {
        // Hundredths of a mile, in steps of five.
        val hundredths = (meters * 100 / Units.METERS_PER_MILE).roundToInt()
        fun set(v: Int) = onChange((v * Units.METERS_PER_MILE / 100).roundToInt())
        Tiles(listOf(25, 50, 100, 200, 300, 500, 600, 1000), hundredths, { distanceWords((it * Units.METERS_PER_MILE / 100).roundToInt(), units) }, ::set)
        val miles = remember { (0..180).toList() }
        val parts = remember { wheelValues(0..95, 5, hundredths % 100) }
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.wheel_miles), miles.map { "$it" }, (hundredths / 100).coerceAtMost(miles.last()), ".", 64.dp) { set(miles[it] * 100 + hundredths % 100) },
                WheelColumn(stringResource(Res.string.wheel_hundredths), parts.map(::two), parts.indexOf(hundredths % 100).coerceAtLeast(0), stringResource(Res.string.unit_miles_short), 64.dp) {
                    set(hundredths / 100 * 100 + parts[it])
                },
            ),
            Modifier.padding(top = 14.dp),
        )
        return
    }
    val swim = sport == Sport.SWIMMING
    val tiles = if (swim) listOf(25, 50, 100, 200, 400, 500, 1000, 1500) else listOf(200, 400, 800, 1000, 2000, 3000, 5000, 10000)
    Tiles(tiles, meters, { distanceWords(it, units) }, onChange)
    val km = remember { (0..299).toList() }
    val rest = remember { wheelValues(0..999, if (swim) 25 else 50, meters % 1000) }
    FitWheels(
        listOf(
            WheelColumn(stringResource(Res.string.wheel_kilometers), km.map { "$it" }, (meters / 1000).coerceAtMost(km.last()), stringResource(Res.string.unit_kilometers_short), 60.dp) { onChange(km[it] * 1000 + meters % 1000) },
            WheelColumn(stringResource(Res.string.wheel_meters), rest.map { "$it" }, rest.indexOf(meters % 1000).coerceAtLeast(0), stringResource(Res.string.unit_meters_short), 72.dp) { onChange(meters / 1000 * 1000 + rest[it]) },
        ),
        Modifier.padding(top = 14.dp),
    )
}

/** Usual values, four to a row. */
@Composable
internal fun Tiles(values: List<Int>, selected: Int, words: (Int) -> UiText, onSelect: (Int) -> Unit) {
    TileGrid(values.map { v -> { m: Modifier -> PickTile(words(v).resolve(), { onSelect(v) }, m, selected = v == selected) } }, Modifier.padding(top = 14.dp), columns = 4)
}

/** How many meters a pace is for: a km, a mile, or a hundred meters or yards in the pool. */
internal fun paceMeters(sport: Sport, units: UnitSystem): Double = when {
    sport == Sport.SWIMMING -> if (units == UnitSystem.IMPERIAL) 91.44 else 100.0
    units == UnitSystem.IMPERIAL -> Units.METERS_PER_MILE
    else -> Units.METERS_PER_KM
}

/** What a step aims for: a pace, a heart-rate zone or range, or nothing. Hands back the change to make to the step. */
@Composable
internal fun TargetSheet(step: StepDraft, sport: Sport, units: UnitSystem, race: Map<Int, Int>, onUse: ((StepDraft) -> StepDraft) -> Unit, onDismiss: () -> Unit) {
    val kinds = listOf(TargetKind.PACE, TargetKind.HR_ZONE, TargetKind.HEART_RATE).filter { it in WorkoutDrafts.targetKinds(sport, step.targetKind) }
    // What an easy step starts from has to be easy too.
    val easy = step.intent == StepIntent.WARMUP || step.intent == StepIntent.RECOVERY || step.intent == StepIntent.COOLDOWN
    var kind by remember { mutableStateOf(step.targetKind.takeIf { it in kinds } ?: TargetKind.HR_ZONE.takeIf { easy && it in kinds } ?: kinds.first()) }
    val per = paceMeters(sport, units)
    val current = remember { step.takeIf { it.targetKind == TargetKind.PACE }?.let { WorkoutDrafts.target(it, units) as? StepTarget.Pace } }
    // Seconds for [per] meters, as the wheels show it.
    fun shown(secondsPerKm: Int) = (secondsPerKm * per / 1000).roundToInt()
    var pace by remember { mutableIntStateOf(shown(current?.secondsPerKm ?: startPace(race[10_000] ?: usualPace(sport), easy))) }
    var tolerance by remember { mutableIntStateOf(current?.let { shown(it.toleranceSeconds) } ?: 5) }
    var zone by remember { mutableIntStateOf(if (easy && step.targetKind != TargetKind.HR_ZONE) 2 else step.zone) }
    var low by remember { mutableIntStateOf(step.hrLow.trim().toIntOrNull() ?: 140) }
    var high by remember { mutableIntStateOf(step.hrHigh.trim().toIntOrNull() ?: 155) }
    val perKm = (pace * 1000 / per).roundToInt()
    val target = when (kind) {
        TargetKind.PACE -> StepTarget.Pace(perKm, (tolerance * 1000 / per).roundToInt())
        TargetKind.HR_ZONE -> StepTarget.HeartRateZone(zone)
        else -> StepTarget.HeartRate(minOf(low, high), maxOf(low, high))
    }
    val single = remember(step) { WorkoutDrafts.duration(step, units) }
    val length = single?.let { WorkoutWords.length(it).resolve() }
    FitSheet(
        title = WorkoutWords.target(target, sport, units)?.resolve().orEmpty().replaceFirstChar { it.uppercase() },
        subtitle = listOfNotNull(
            if (kind == TargetKind.PACE) WorkoutWords.paceUnit(sport, units).resolve() else null,
            length?.takeIf { single !is StepDuration.LapButton }?.let { stringResource(Res.string.pick_for_each, it) },
        ).joinToString(", ").ifEmpty { null },
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(
                stringResource(
                    when (kind) {
                        TargetKind.PACE -> Res.string.pick_use_pace
                        TargetKind.HR_ZONE -> Res.string.pick_use_zone
                        else -> Res.string.pick_use_heart_rate
                    },
                ),
                { sheet.close { onUse { WorkoutDrafts.withTarget(it, target, units) ?: it } } },
                Modifier.weight(1f).testTag(TestTags.PICK_USE),
            )
            FitSecondaryButton(stringResource(Res.string.pick_no_target), { sheet.close { onUse { it.copy(targetKind = TargetKind.OPEN) } } }, container = FitColors.Field)
        },
    ) {
        if (kinds.size > 1) FitSegments(kinds.map { it to stringResource(it.label) }, kind, { kind = it }, container = FitColors.Field)
        when (kind) {
            TargetKind.PACE -> PacePicker(pace, tolerance, sport, race.mapValues { shown(it.value) }, { pace = it }, { tolerance = it })
            TargetKind.HR_ZONE -> ZonePicker(zone) { zone = it }
            else -> {
                val values = remember { wheelValues(60..220, 5, low, high) }
                val bpm = stringResource(Res.string.unit_bpm)
                FitWheels(
                    listOf(
                        WheelColumn(stringResource(Res.string.wheel_from), values.map { "$it" }, values.indexOf(low).coerceAtLeast(0), "–", 76.dp) { low = values[it] },
                        WheelColumn(stringResource(Res.string.wheel_to), values.map { "$it" }, values.indexOf(high).coerceAtLeast(0), bpm, 76.dp) { high = values[it] },
                    ),
                    Modifier.padding(top = 14.dp),
                )
            }
        }
    }
}

/** Where the pace wheels start for a step without a pace: at [known], or a quarter slower, to five seconds, where it is meant to be easy. */
internal fun startPace(known: Int, easy: Boolean): Int = if (easy) (known * 1.25 / 5).roundToInt() * 5 else known

/** Where the pace wheels start for a sport when nothing is known, in seconds per km. */
private fun usualPace(sport: Sport): Int = when (sport) {
    Sport.CYCLING -> 120
    Sport.SWIMMING -> 1200
    Sport.WALKING, Sport.HIKING -> 660
    else -> 300
}

@Composable
private fun ColumnScope.PacePicker(pace: Int, tolerance: Int, sport: Sport, race: Map<Int, Int>, onPace: (Int) -> Unit, onTolerance: (Int) -> Unit) {
    val known = listOf(5_000 to Res.string.pace_5k, 10_000 to Res.string.pace_10k, 21_097 to Res.string.pace_half, 42_195 to Res.string.pace_marathon)
        .mapNotNull { (meters, label) -> race.entries.firstOrNull { kotlin.math.abs(it.key - meters) < 60 }?.let { label to it.value } }
    // A pace taken from a tile stands on the wheel too, between the steps of five seconds.
    var exact by remember { mutableIntStateOf(pace) }
    if (sport == Sport.RUNNING && known.isNotEmpty()) {
        TileGrid(
            known.map { (label, seconds) ->
                { m: Modifier ->
                    PickTile(TrainingFormat.clock(seconds), {
                        exact = seconds
                        onPace(seconds)
                    }, m, label = stringResource(label), selected = pace == seconds)
                }
            },
            Modifier.padding(top = 14.dp),
        )
    }
    val minutes = remember { (0..59).toList() }
    val seconds = remember(exact) { wheelValues(0..55, 5, exact % 60) }
    FitWheels(
        listOf(
            WheelColumn(stringResource(Res.string.wheel_minutes), minutes.map { "$it" }, (pace / 60).coerceIn(0, 59), stringResource(Res.string.unit_minutes_short), 56.dp) { onPace(minutes[it] * 60 + pace % 60) },
            WheelColumn(stringResource(Res.string.wheel_seconds), seconds.map(::two), seconds.indexOf(pace % 60).coerceAtLeast(0), stringResource(Res.string.unit_seconds_short), 56.dp) { onPace(pace / 60 * 60 + seconds[it]) },
        ),
        Modifier.padding(top = 14.dp),
    )
    Text(stringResource(Res.string.editor_give_or_take), Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = FitColors.Muted)
    val choices = remember { wheelValues(0..15, 5, tolerance) }
    FitSegments(choices.map { it to if (it == 0) stringResource(Res.string.pick_exact) else stringResource(Res.string.value_seconds, it) }, tolerance, onTolerance, container = FitColors.Field)
}

@Composable
private fun ZonePicker(zone: Int, onZone: (Int) -> Unit) {
    val words = listOf(Res.string.zone_1, Res.string.zone_2, Res.string.zone_3, Res.string.zone_4, Res.string.zone_5)
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TileGrid(
            words.mapIndexed { i, word ->
                { m: Modifier -> PickTile(stringResource(Res.string.editor_zone_n, i + 1), { onZone(i + 1) }, m, label = stringResource(word), selected = zone == i + 1) }
            },
        )
        SmallNote(stringResource(Res.string.editor_zones_note))
    }
}
