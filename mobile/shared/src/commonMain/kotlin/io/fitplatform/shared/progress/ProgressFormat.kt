package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.LoadPointDto
import io.fitplatform.contracts.api.progress.ProgressWeekDto
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.count_months
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.count_years
import io.fitplatform.shared.resources.no_runs
import io.fitplatform.shared.resources.progress_load_line
import io.fitplatform.shared.resources.progress_week_description
import io.fitplatform.shared.resources.progress_week_so_far
import io.fitplatform.shared.resources.race_half_marathon
import io.fitplatform.shared.resources.race_marathon
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.uiText
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Progress as text: weeks, loads and predictions in your units, in the phone's language (formats.xml). */
object ProgressFormat {
    /** The dates written as 2026-12-17 in [text]. */
    fun datesIn(text: String): Set<LocalDate> =
        Regex("""\b\d{4}-\d{2}-\d{2}\b""").findAll(text).mapNotNull { m -> runCatching { LocalDate.parse(m.value) }.getOrNull() }.toSet()

    fun rangeLabel(weeks: Int): UiText = when (weeks) {
        26 -> UiText.Counted(Res.plurals.count_months, 6)
        52 -> UiText.Counted(Res.plurals.count_years, 1)
        else -> UiText.Counted(Res.plurals.count_weeks, weeks)
    }

    fun weekRange(start: LocalDate): UiText = TrainingFormat.range(start, start.plus(DatePeriod(days = 6)))

    /** "3 runs · 2:10:00 · 24.10 km · 5:23 /km"; "No runs". */
    fun weekLine(w: ProgressWeekDto, units: UnitSystem): UiText {
        if (w.runs == 0) return uiText(Res.string.no_runs)
        return listOfNotNull(
            UiText.Counted(Res.plurals.runs_count, w.runs),
            ActivityFormat.duration(w.seconds)?.let { UiText.Plain(it) },
            ActivityFormat.distance(w.meters, units),
            w.paceSecondsPerKm?.takeIf { it > 0 }?.let { ActivityFormat.pace(1000.0 / it, units) },
        ).joinedBy()
    }

    /** What a bar is, for screen readers and under the chart: "7–13 Dec: 3 runs · …", this week "so far". */
    fun weekDescription(w: ProgressWeekDto, units: UnitSystem, thisWeek: Boolean): UiText =
        if (thisWeek) uiText(Res.string.progress_week_so_far, weekLine(w, units))
        else uiText(Res.string.progress_week_description, weekRange(w.startsOn), weekLine(w, units))

    /** A week's bar: hours, or kilometres or miles. */
    fun volume(w: ProgressWeekDto, measure: VolumeMeasure, units: UnitSystem): Double = when (measure) {
        VolumeMeasure.TIME -> w.seconds / 3600
        VolumeMeasure.DISTANCE -> w.meters / (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else 1000.0)
    }

    /** An axis tick of [volume]: "1 h 30 min", "20 km". */
    fun volumeTick(value: Double, measure: VolumeMeasure, units: UnitSystem): UiText = when (measure) {
        VolumeMeasure.TIME -> if (value == 0.0) UiText.Plain("0") else TrainingFormat.hoursMinutes((value * 3600).roundToInt())
        VolumeMeasure.DISTANCE -> ActivityFormat.distanceUnit(UiText.Number(number(value)), units)
    }

    /** "1 Dec": a short date for axis labels. */
    fun shortDate(date: LocalDate): UiText = Dates.dayMonth(date)

    /** "Fitness 48.2 · Fatigue 50.0 · Form −1.8". */
    fun loadLine(p: LoadPointDto): UiText =
        uiText(Res.string.progress_load_line, decimalText(p.fitness), decimalText(p.fatigue), UiText.Number(signed(p.form)))

    fun signed(v: Double): String = if (v < 0) "−${decimal(abs(v))}" else decimal(v)

    /** One decimal, "48.2", with "." as the point. */
    fun decimal(v: Double): String {
        val tenths = (v * 10).roundToInt()
        return "${tenths / 10}.${abs(tenths % 10)}"
    }

    fun signedText(v: Double): UiText = UiText.Number(signed(v))

    /** One decimal, in the phone's language: "48.2", "48,2". */
    fun decimalText(v: Double): UiText = UiText.Number(decimal(v))

    /** All its decimals, one or two: "50.3", "47.12", "51.0". */
    fun preciseText(v: Double): UiText = UiText.Number(precise(v))

    /** The same, but a whole number stays one: it may have come without decimals. */
    fun asSentText(v: Double): UiText = UiText.Number(precise(v).removeSuffix(".0"))

    private fun precise(v: Double): String = ((v * 100).roundToInt() / 100.0).toString()

    /** An axis tick: one decimal, without a trailing ".0". */
    fun tick(v: Double): UiText = UiText.Number(decimal(v).removeSuffix(".0"))

    /** 5 km, 10 km, Half marathon, Marathon; otherwise the distance. */
    fun raceName(meters: Double, units: UnitSystem): UiText = when (meters) {
        21_097.5 -> uiText(Res.string.race_half_marathon)
        42_195.0 -> uiText(Res.string.race_marathon)
        else -> if (units == UnitSystem.METRIC && meters % 1000 == 0.0) {
            ActivityFormat.distanceUnit((meters / 1000).toInt().toString(), units)
        } else {
            ActivityFormat.distance(meters, units) ?: UiText.Plain("")
        }
    }

    /** "22:00 · 4:24 /km". */
    fun prediction(meters: Double, seconds: Int, units: UnitSystem): UiText =
        listOfNotNull(
            ActivityFormat.duration(seconds.toDouble())?.let { UiText.Plain(it) },
            ActivityFormat.pace(meters / seconds, units),
        ).joinedBy()

    /** "22:10 · Morning run · 13 Dec 2026". */
    fun record(r: PersonalRecordDto, zone: TimeZone): UiText {
        val on = r.achievedAt.toLocalDateTime(zone).date
        return listOfNotNull(
            ActivityFormat.duration(r.elapsedS)?.let { UiText.Plain(it) },
            UiText.Plain(r.activityName),
            Dates.dayMonthYear(on),
        ).joinedBy()
    }

    private fun number(v: Double): String = if (v == floor(v)) v.toInt().toString() else decimal(v)
}
