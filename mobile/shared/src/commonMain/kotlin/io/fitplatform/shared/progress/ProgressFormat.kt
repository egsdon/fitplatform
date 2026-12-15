package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.activity.PersonalRecordDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.LoadPointDto
import io.fitplatform.contracts.api.progress.ProgressWeekDto
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

/** Progress as text: weeks, loads and predictions in your units. */
object ProgressFormat {
    fun rangeLabel(weeks: Int): String = when (weeks) {
        12 -> "12 weeks"
        26 -> "6 months"
        52 -> "1 year"
        else -> "$weeks weeks"
    }

    fun weekRange(start: LocalDate): String = TrainingFormat.range(start, start.plus(DatePeriod(days = 6)))

    /** "3 runs · 2:10:00 · 24.10 km · 5:23 /km"; "No runs". */
    fun weekLine(w: ProgressWeekDto, units: UnitSystem): String {
        if (w.runs == 0) return "No runs"
        return listOfNotNull(
            "${w.runs} run${if (w.runs == 1) "" else "s"}",
            ActivityFormat.duration(w.seconds),
            ActivityFormat.distance(w.meters, units),
            w.paceSecondsPerKm?.takeIf { it > 0 }?.let { ActivityFormat.pace(1000.0 / it, units) },
        ).joinToString(" · ")
    }

    /** What a bar is, for screen readers and under the chart: "7–13 Dec: 3 runs · …", this week "so far". */
    fun weekDescription(w: ProgressWeekDto, units: UnitSystem, thisWeek: Boolean): String =
        "${if (thisWeek) "This week, so far" else weekRange(w.startsOn)}: ${weekLine(w, units)}"

    /** A week's bar: hours, or kilometres or miles. */
    fun volume(w: ProgressWeekDto, measure: VolumeMeasure, units: UnitSystem): Double = when (measure) {
        VolumeMeasure.TIME -> w.seconds / 3600
        VolumeMeasure.DISTANCE -> w.meters / (if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else 1000.0)
    }

    /** An axis tick of [volume]: "1 h 30 min", "20 km". */
    fun volumeTick(value: Double, measure: VolumeMeasure, units: UnitSystem): String = when (measure) {
        VolumeMeasure.TIME -> if (value == 0.0) "0" else TrainingFormat.hoursMinutes((value * 3600).roundToInt())
        VolumeMeasure.DISTANCE -> "${number(value)} ${if (units == UnitSystem.IMPERIAL) "mi" else "km"}"
    }

    /** "1 Dec": a short date for axis labels. */
    fun shortDate(date: LocalDate): String = "${date.day} ${io.fitplatform.shared.calendar.month(date)}"

    /** "Fitness 48.2 · Fatigue 50.0 · Form −1.8". */
    fun loadLine(p: LoadPointDto): String = "Fitness ${decimal(p.fitness)} · Fatigue ${decimal(p.fatigue)} · Form ${signed(p.form)}"

    fun signed(v: Double): String = if (v < 0) "−${decimal(abs(v))}" else decimal(v)

    fun decimal(v: Double): String {
        val tenths = (v * 10).roundToInt()
        return "${tenths / 10}.${abs(tenths % 10)}"
    }

    /** 5 km, 10 km, Half marathon, Marathon; otherwise the distance. */
    fun raceName(meters: Double, units: UnitSystem): String = when (meters) {
        21_097.5 -> "Half marathon"
        42_195.0 -> "Marathon"
        else -> ActivityFormat.distance(meters, units)?.let { if (units == UnitSystem.METRIC && meters % 1000 == 0.0) "${(meters / 1000).toInt()} km" else it } ?: ""
    }

    /** "22:00 · 4:24 /km". */
    fun prediction(meters: Double, seconds: Int, units: UnitSystem): String =
        listOfNotNull(ActivityFormat.duration(seconds.toDouble()), ActivityFormat.pace(meters / seconds, units)).joinToString(" · ")

    /** "22:10 · Morning run · 13 Dec 2026". */
    fun record(r: PersonalRecordDto, zone: TimeZone): String {
        val on = r.achievedAt.toLocalDateTime(zone).date
        return listOfNotNull(ActivityFormat.duration(r.elapsedS), r.activityName, "${shortDate(on)} ${on.year}").joinToString(" · ")
    }

    private fun number(v: Double): String = if (v == floor(v)) v.toInt().toString() else decimal(v)

    private fun floor(v: Double) = kotlin.math.floor(v)
}
