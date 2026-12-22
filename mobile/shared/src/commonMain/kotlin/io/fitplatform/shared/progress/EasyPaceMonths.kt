package io.fitplatform.shared.progress

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.progress.EasyPaceDto
import io.fitplatform.contracts.api.progress.EasyPaceMonthDto
import io.fitplatform.contracts.units.Units
import kotlin.math.roundToInt
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

internal object EasyPaceMonths {
    /** Seconds a km the chart covers at least, so that a few seconds don't look like a leap. */
    const val MIN_SPAN = 40.0

    /** Every month from the first with a pace to this one; null where there was too little easy running. */
    fun of(e: EasyPaceDto, today: LocalDate): List<Pair<LocalDate, EasyPaceMonthDto?>> {
        val byMonth = e.months.associateBy { it.month }
        val last = maxOf(LocalDate(today.year, today.month, 1), e.months.last().month)
        return generateSequence(e.months.first().month) { it.plus(DatePeriod(months = 1)) }.takeWhile { it <= last }.map { it to byMonth[it] }.toList()
    }

    /** Seconds a km or mile that [now] is faster than [then], as the two paces are shown; negative when slower. */
    fun faster(then: Int, now: Int, units: UnitSystem): Int {
        val unit = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE / 1000 else 1.0
        return (then * unit).roundToInt() - (now * unit).roundToInt()
    }
}
