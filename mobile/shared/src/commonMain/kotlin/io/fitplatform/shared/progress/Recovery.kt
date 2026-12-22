package io.fitplatform.shared.progress

import androidx.compose.ui.graphics.Color
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitTone
import io.fitplatform.shared.profile.BodyUnits
import io.fitplatform.shared.resources.progress_recovery_note_highest
import kotlinx.datetime.LocalDate
import io.fitplatform.shared.resources.progress_today
import io.fitplatform.shared.resources.progress_body
import io.fitplatform.shared.resources.recovery_hint_battery
import io.fitplatform.shared.resources.recovery_hint_sleep
import io.fitplatform.shared.resources.recovery_hint_hrv
import io.fitplatform.shared.resources.recovery_step_goal
import io.fitplatform.shared.resources.recovery_steps
import io.fitplatform.shared.resources.recovery_intensity
import io.fitplatform.shared.resources.progress_recovery_note_total
import io.fitplatform.shared.resources.recovery_intensity_goal
import io.fitplatform.shared.resources.recovery_intensity_minutes
import io.fitplatform.shared.resources.unit_minutes_short
import io.fitplatform.shared.resources.recovery_intensity_week
import io.fitplatform.shared.resources.recovery_stress
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.RecoveryDto
import io.fitplatform.contracts.api.progress.RecoveryWeekDto
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitLineChart
import io.fitplatform.designsystem.FitSegments
import io.fitplatform.designsystem.LineSeries
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.StatGrid
import io.fitplatform.designsystem.StatValue
import io.fitplatform.shared.UiText
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.home_last_night
import io.fitplatform.shared.resources.progress_recovery
import io.fitplatform.shared.resources.progress_recovery_description
import io.fitplatform.shared.resources.progress_recovery_note
import io.fitplatform.shared.resources.progress_week_value
import io.fitplatform.shared.resources.recovery_body_battery
import io.fitplatform.shared.resources.recovery_hrv
import io.fitplatform.shared.resources.recovery_hrv_balanced
import io.fitplatform.shared.resources.recovery_hrv_low
import io.fitplatform.shared.resources.recovery_hrv_poor
import io.fitplatform.shared.resources.recovery_hrv_unbalanced
import io.fitplatform.shared.resources.recovery_resting
import io.fitplatform.shared.resources.recovery_sleep
import io.fitplatform.shared.resources.recovery_sleep_score
import io.fitplatform.shared.resources.recovery_weight
import io.fitplatform.shared.resources.unit_bpm
import io.fitplatform.shared.resources.unit_ms
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** What Garmin measured for each week, as the chart can show it. */
enum class RecoveryMeasure(val tone: FitTone, val value: (RecoveryWeekDto) -> Double?) {
    SLEEP(FitTone.NIGHT, { w -> w.sleepSeconds?.let { it / 3600.0 } }),
    HRV(FitTone.NIGHT, { it.hrv?.toDouble() }),
    BATTERY(FitTone.DAY, { it.bodyBatteryHigh?.toDouble() }),
    STRESS(FitTone.DAY, { it.stress?.toDouble() }),
    STEPS(FitTone.DAY, { it.steps?.toDouble() }),
    INTENSITY(FitTone.RUN, { it.intensityMinutes?.toDouble() }),
    RESTING(FitTone.NIGHT, { it.restingHr?.toDouble() }),
    WEIGHT(FitTone.DAY, { it.weightKg }),
    ;

    companion object {
        /** The two sections' choices: how you recovered, and your body day to day. */
        val RECOVERY = listOf(SLEEP, HRV, STRESS)
        val BODY = listOf(STEPS, INTENSITY, RESTING, WEIGHT)
    }
}

/** A number of last night or today: its words, and a remark under it. */
data class Figure(val value: UiText, val label: UiText, val note: UiText?, val measure: RecoveryMeasure)

object RecoveryFormat {
    /** Last night's sleep, HRV and today's Body Battery, the ones Garmin sent. */
    fun night(r: RecoveryDto): List<Figure> = buildList {
        val n = r.lastNight
        n?.sleepSeconds?.let { add(Figure(TrainingFormat.hoursMinutesShort(it), uiText(Res.string.recovery_sleep), n.sleepScore?.let { s -> uiText(Res.string.recovery_sleep_score, s) }, RecoveryMeasure.SLEEP)) }
        n?.hrv?.let { add(Figure(UiText.Number("$it"), uiText(Res.string.recovery_hrv), hrvStatus(n.hrvStatus), RecoveryMeasure.HRV)) }
        r.bodyBattery?.let { add(Figure(UiText.Number("$it"), uiText(Res.string.recovery_body_battery), null, RecoveryMeasure.BATTERY)) }
    }

    /** Today's steps, this week's intensity minutes, resting heart rate and newest weight, the ones Garmin sent. */
    fun body(r: RecoveryDto, units: UnitSystem): List<Figure> = buildList {
        r.steps?.let { add(Figure(UiText.Plain(grouped(it)), uiText(Res.string.recovery_steps), r.stepGoal?.let { g -> uiText(Res.string.recovery_step_goal, grouped(g)) }, RecoveryMeasure.STEPS)) }
        r.intensityMinutes?.let {
            add(Figure(UiText.Number("$it"), uiText(Res.string.recovery_intensity_minutes), r.intensityGoal?.let { g -> uiText(Res.string.recovery_intensity_goal, "$g") } ?: uiText(Res.string.recovery_intensity_week), RecoveryMeasure.INTENSITY))
        }
        r.restingHr?.let { add(Figure(UiText.Number("$it"), uiText(Res.string.recovery_resting), null, RecoveryMeasure.RESTING)) }
        r.weightKg?.let { add(Figure(value(RecoveryMeasure.WEIGHT, it, units), uiText(Res.string.recovery_weight), null, RecoveryMeasure.WEIGHT)) }
    }

    /**
     * One plain line for a day with a workout planned, when last night or Body Battery says to go easy: a rule, the
     * same every time, not advice made up. Null when all is well or Garmin hasn't sent today's numbers.
     */
    fun hint(r: RecoveryDto, today: LocalDate): UiText? {
        val n = r.lastNight?.takeIf { it.date == today }
        return when {
            n?.hrvStatus == "LOW" || n?.hrvStatus == "POOR" -> uiText(Res.string.recovery_hint_hrv)
            n?.sleepSeconds != null && n.sleepSeconds!! < SHORT_NIGHT_S -> uiText(Res.string.recovery_hint_sleep)
            r.bodyBatteryHigh != null && r.bodyBatteryHigh!! < LOW_BODY_BATTERY -> uiText(Res.string.recovery_hint_battery)
            else -> null
        }
    }

    /** 8412 is "8 412", with a narrow space that doesn't break. */
    fun grouped(n: Int): String = n.toString().reversed().chunked(3).joinToString("\u202F").reversed()

    /** Under 6 hours. */
    const val SHORT_NIGHT_S = 6 * 3600

    /** Didn't charge above this overnight. */
    const val LOW_BODY_BATTERY = 40

    fun hrvStatus(status: String?): UiText? = when (status) {
        "BALANCED" -> uiText(Res.string.recovery_hrv_balanced)
        "UNBALANCED" -> uiText(Res.string.recovery_hrv_unbalanced)
        "LOW" -> uiText(Res.string.recovery_hrv_low)
        "POOR" -> uiText(Res.string.recovery_hrv_poor)
        else -> null
    }

    fun label(m: RecoveryMeasure): UiText = uiText(
        when (m) {
            RecoveryMeasure.SLEEP -> Res.string.recovery_sleep
            RecoveryMeasure.HRV -> Res.string.recovery_hrv
            RecoveryMeasure.BATTERY -> Res.string.recovery_body_battery
            RecoveryMeasure.STRESS -> Res.string.recovery_stress
            RecoveryMeasure.STEPS -> Res.string.recovery_steps
            RecoveryMeasure.INTENSITY -> Res.string.recovery_intensity
            RecoveryMeasure.RESTING -> Res.string.recovery_resting
            RecoveryMeasure.WEIGHT -> Res.string.recovery_weight
        },
    )

    /** A week's value as said: "7 h 12", "52 ms", "31", "8 412", "48 bpm", "72.4 kg". */
    fun value(m: RecoveryMeasure, v: Double, units: UnitSystem = UnitSystem.METRIC): UiText = when (m) {
        RecoveryMeasure.SLEEP -> TrainingFormat.hoursMinutesShort((v * 3600).roundToInt())
        RecoveryMeasure.BATTERY, RecoveryMeasure.STRESS -> UiText.Number("${v.roundToInt()}")
        RecoveryMeasure.STEPS -> UiText.Plain(grouped(v.roundToInt()))
        RecoveryMeasure.INTENSITY -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_minutes_short)))
        RecoveryMeasure.HRV -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_ms)))
        RecoveryMeasure.RESTING -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_bpm)))
        RecoveryMeasure.WEIGHT -> BodyUnits.weight(v, units)
    }
}

/** Last night's numbers side by side; nothing when Garmin sent none of them. */
@Composable
fun NightStats(r: RecoveryDto, modifier: Modifier = Modifier) {
    val stats = RecoveryFormat.night(r)
    if (stats.isEmpty()) return
    StatGrid(
        stats.map { it.stat() },
        modifier,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Garmin's sleep, HRV and stress: last night, then week by week, one at a time. */
@Composable
internal fun Recovery(p: ProgressDto, r: RecoveryDto, units: UnitSystem) {
    SectionTitle(stringResource(Res.string.progress_recovery), remark = r.lastNight?.let { stringResource(Res.string.home_last_night) })
    NightStats(r)
    ByWeek(p, r, RecoveryMeasure.RECOVERY, units, Modifier.padding(top = 20.dp))
}

/** Steps, resting heart rate and weight: today, then week by week. */
@Composable
internal fun Body(p: ProgressDto, r: RecoveryDto, units: UnitSystem) {
    val today = RecoveryFormat.body(r, units)
    SectionTitle(stringResource(Res.string.progress_body), remark = if (r.steps != null) stringResource(Res.string.progress_today) else null)
    if (today.isNotEmpty()) {
        StatGrid(today.map { it.stat() }, style = MaterialTheme.typography.titleLarge)
    }
    ByWeek(p, r, RecoveryMeasure.BODY, units, Modifier.padding(top = if (today.isEmpty()) 0.dp else 20.dp))
}

@Composable
private fun Figure.stat() = StatValue(value.resolve(), label.resolve(), note?.resolve(), measure.tone.text)

/** Whether [Body] has anything to show. */
internal fun hasBody(r: RecoveryDto) = RecoveryFormat.body(r, UnitSystem.METRIC).isNotEmpty() || RecoveryMeasure.BODY.any { m -> r.weeks.count { m.value(it) != null } > 1 }

/** One of [options] week by week, picked above the line; only those with two weeks or more to draw a line through. */
@Composable
private fun ByWeek(p: ProgressDto, r: RecoveryDto, options: List<RecoveryMeasure>, units: UnitSystem, modifier: Modifier) {
    val measures = options.filter { m -> r.weeks.count { m.value(it) != null } > 1 }
    if (measures.isEmpty()) return
    var chosen by rememberSaveable(options) { mutableStateOf(measures.first()) }
    val measure = chosen.takeIf { it in measures } ?: measures.first()
    FitSegments(measures.map { it to RecoveryFormat.label(it).resolve() }, measure, { chosen = it }, modifier, container = FitColors.Top)
    RecoveryByWeek(p, r, measure, units, Modifier.padding(top = 26.dp))
}

/** One measure week by week, and whether a week is its average or its total. */
@Composable
internal fun RecoveryByWeek(p: ProgressDto, r: RecoveryDto, measure: RecoveryMeasure, units: UnitSystem = UnitSystem.METRIC, modifier: Modifier = Modifier) {
    val byWeek = remember(p, r, measure) { p.weeks.map { w -> r.weeks.firstOrNull { it.startsOn == w.startsOn }?.let(measure.value) } }
    if (byWeek.count { it != null } < 2) return
    WeekLine(p, RecoveryFormat.label(measure).resolve(), byWeek, { RecoveryFormat.value(measure, it, units) }, measure.tone.line, modifier)
    val note = when (measure) {
        RecoveryMeasure.INTENSITY -> Res.string.progress_recovery_note_total
        RecoveryMeasure.BATTERY -> Res.string.progress_recovery_note_highest
        else -> Res.string.progress_recovery_note
    }
    SmallNote(stringResource(note), Modifier.padding(top = 10.dp))
}

/** A value for each of the weeks of [p] as a line; a tap says one of them. Nothing with fewer than two to draw a line through. */
@Composable
internal fun WeekLine(p: ProgressDto, name: String, byWeek: List<Double?>, words: (Double) -> UiText, line: Color, modifier: Modifier = Modifier) {
    if (byWeek.count { it != null } < 2) return
    var picked by remember(name, byWeek) { mutableStateOf<Int?>(null) }
    FitLineChart(
        series = listOf(LineSeries(name, byWeek, line)),
        selected = picked,
        onSelect = { i -> picked = i.takeIf { byWeek[it] != null } },
        xLabels = weekLabels(p),
        description = stringResource(Res.string.progress_recovery_description, name),
        height = 110.dp,
        modifier = modifier,
        selectedLabel = picked?.let { i ->
            byWeek[i]?.let { stringResource(Res.string.progress_week_value, words(it).resolve(), ProgressFormat.shortDate(p.weeks[i].startsOn).resolve()) }
        },
    )
}
