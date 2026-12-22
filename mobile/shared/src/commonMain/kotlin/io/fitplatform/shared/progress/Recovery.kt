package io.fitplatform.shared.progress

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
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.resources.unit_ms
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** What Garmin measured for each week, as the chart can show it. */
enum class RecoveryMeasure(val value: (RecoveryWeekDto) -> Double?) {
    SLEEP({ w -> w.sleepSeconds?.let { it / 3600.0 } }),
    HRV({ it.hrv?.toDouble() }),
    BATTERY({ it.bodyBatteryHigh?.toDouble() }),
    STRESS({ it.stress?.toDouble() }),
    STEPS({ it.steps?.toDouble() }),
    INTENSITY({ it.intensityMinutes?.toDouble() }),
    RESTING({ it.restingHr?.toDouble() }),
    WEIGHT({ it.weightKg }),
    ;

    companion object {
        /** The two sections' choices: how you recovered, and your body day to day. */
        val RECOVERY = listOf(SLEEP, HRV, STRESS)
        val BODY = listOf(STEPS, INTENSITY, RESTING, WEIGHT)
    }
}

object RecoveryFormat {
    /** Last night's sleep, HRV and today's Body Battery, the ones Garmin sent. */
    fun night(r: RecoveryDto): List<Triple<UiText, UiText, UiText?>> = buildList {
        val n = r.lastNight
        n?.sleepSeconds?.let { add(Triple(TrainingFormat.hoursMinutesShort(it), uiText(Res.string.recovery_sleep), n.sleepScore?.let { s -> uiText(Res.string.recovery_sleep_score, s) })) }
        n?.hrv?.let { add(Triple(UiText.Number("$it"), uiText(Res.string.recovery_hrv), hrvStatus(n.hrvStatus))) }
        r.bodyBattery?.let { add(Triple(UiText.Number("$it"), uiText(Res.string.recovery_body_battery), null)) }
    }

    /** Today's steps, this week's intensity minutes, resting heart rate and newest weight, the ones Garmin sent. */
    fun body(r: RecoveryDto): List<Triple<UiText, UiText, UiText?>> = buildList {
        r.steps?.let { add(Triple(UiText.Plain(grouped(it)), uiText(Res.string.recovery_steps), r.stepGoal?.let { g -> uiText(Res.string.recovery_step_goal, grouped(g)) })) }
        r.intensityMinutes?.let {
            add(Triple(UiText.Number("$it"), uiText(Res.string.recovery_intensity_minutes), r.intensityGoal?.let { g -> uiText(Res.string.recovery_intensity_goal, "$g") } ?: uiText(Res.string.recovery_intensity_week)))
        }
        r.restingHr?.let { add(Triple(UiText.Number("$it"), uiText(Res.string.recovery_resting), null)) }
        r.weightKg?.let { add(Triple(value(RecoveryMeasure.WEIGHT, it), uiText(Res.string.recovery_weight), null)) }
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
    fun value(m: RecoveryMeasure, v: Double): UiText = when (m) {
        RecoveryMeasure.SLEEP -> TrainingFormat.hoursMinutesShort((v * 3600).roundToInt())
        RecoveryMeasure.BATTERY, RecoveryMeasure.STRESS -> UiText.Number("${v.roundToInt()}")
        RecoveryMeasure.STEPS -> UiText.Plain(grouped(v.roundToInt()))
        RecoveryMeasure.INTENSITY -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_minutes_short)))
        RecoveryMeasure.HRV -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_ms)))
        RecoveryMeasure.RESTING -> UiText.Joined(listOf(UiText.Number("${v.roundToInt()}"), uiText(Res.string.unit_bpm)))
        RecoveryMeasure.WEIGHT -> UiText.Joined(listOf(UiText.Number(ProgressFormat.decimal(v)), uiText(Res.string.unit_kg)))
    }
}

/** Last night's numbers side by side; nothing when Garmin sent none of them. */
@Composable
fun NightStats(r: RecoveryDto, modifier: Modifier = Modifier) {
    val stats = RecoveryFormat.night(r)
    if (stats.isEmpty()) return
    StatGrid(
        stats.map { (value, label, note) -> StatValue(value.resolve(), label.resolve(), note?.resolve()) },
        modifier,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Garmin's sleep, HRV and stress: last night, then week by week, one at a time. */
@Composable
internal fun Recovery(p: ProgressDto, r: RecoveryDto) {
    SectionTitle(stringResource(Res.string.progress_recovery), remark = r.lastNight?.let { stringResource(Res.string.home_last_night) })
    NightStats(r)
    ByWeek(p, r, RecoveryMeasure.RECOVERY, Modifier.padding(top = 20.dp))
}

/** Steps, resting heart rate and weight: today, then week by week. */
@Composable
internal fun Body(p: ProgressDto, r: RecoveryDto) {
    val today = RecoveryFormat.body(r)
    SectionTitle(stringResource(Res.string.progress_body), remark = if (r.steps != null) stringResource(Res.string.progress_today) else null)
    if (today.isNotEmpty()) {
        StatGrid(today.map { (value, label, note) -> StatValue(value.resolve(), label.resolve(), note?.resolve()) }, style = MaterialTheme.typography.titleLarge)
    }
    ByWeek(p, r, RecoveryMeasure.BODY, Modifier.padding(top = if (today.isEmpty()) 0.dp else 20.dp))
}

/** Whether [Body] has anything to show. */
internal fun hasBody(r: RecoveryDto) = RecoveryFormat.body(r).isNotEmpty() || RecoveryMeasure.BODY.any { m -> r.weeks.count { m.value(it) != null } > 1 }

/** One of [options] week by week, picked above the line; only those with two weeks or more to draw a line through. */
@Composable
private fun ByWeek(p: ProgressDto, r: RecoveryDto, options: List<RecoveryMeasure>, modifier: Modifier) {
    val measures = options.filter { m -> r.weeks.count { m.value(it) != null } > 1 }
    if (measures.isEmpty()) return
    var chosen by rememberSaveable(options) { mutableStateOf(measures.first()) }
    val measure = chosen.takeIf { it in measures } ?: measures.first()
    FitSegments(measures.map { it to RecoveryFormat.label(it).resolve() }, measure, { chosen = it }, modifier, container = FitColors.Top)
    RecoveryByWeek(p, r, measure, Modifier.padding(top = 26.dp))
}

/** One measure week by week, and whether a week is its average or its total. */
@Composable
internal fun RecoveryByWeek(p: ProgressDto, r: RecoveryDto, measure: RecoveryMeasure, modifier: Modifier = Modifier) {
    val byWeek = remember(p, r, measure) { p.weeks.map { w -> r.weeks.firstOrNull { it.startsOn == w.startsOn }?.let(measure.value) } }
    if (byWeek.count { it != null } < 2) return
    WeekLine(p, RecoveryFormat.label(measure).resolve(), byWeek, { RecoveryFormat.value(measure, it) }, modifier)
    val note = when (measure) {
        RecoveryMeasure.INTENSITY -> Res.string.progress_recovery_note_total
        RecoveryMeasure.BATTERY -> Res.string.progress_recovery_note_highest
        else -> Res.string.progress_recovery_note
    }
    SmallNote(stringResource(note), Modifier.padding(top = 10.dp))
}

/** A value for each of the weeks of [p] as a line; a tap says one of them. Nothing with fewer than two to draw a line through. */
@Composable
internal fun WeekLine(p: ProgressDto, name: String, byWeek: List<Double?>, words: (Double) -> UiText, modifier: Modifier = Modifier) {
    if (byWeek.count { it != null } < 2) return
    var picked by remember(name, byWeek) { mutableStateOf<Int?>(null) }
    FitLineChart(
        series = listOf(LineSeries(name, byWeek, FitColors.White)),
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
