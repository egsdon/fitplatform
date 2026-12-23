package io.fitplatform.contracts.rank

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** Three months, from January, April, July or October. Points of one don't count in the next, so everyone starts level. */
data class Season(val start: LocalDate) {
    val next: Season get() = Season(start.plus(DatePeriod(months = 3)))
    val last: LocalDate get() = next.start.minus(DatePeriod(days = 1))

    operator fun contains(day: LocalDate): Boolean = day in start..last

    companion object {
        fun of(day: LocalDate) = Season(LocalDate(day.year, (day.month.number - 1) / 3 * 3 + 1, 1))
    }
}
