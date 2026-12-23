package io.fitplatform.contracts.rank

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

object Birthday {
    /** Whether [day] is a birthday of someone [born] then; for 29 February the 28th in the years without one. */
    fun on(born: LocalDate, day: LocalDate): Boolean = day.year > born.year && day == inYear(born, day.year)

    fun inYear(born: LocalDate, year: Int): LocalDate =
        if (born.month.number == 2 && born.day == 29 && !leap(year)) LocalDate(year, 2, 28) else LocalDate(year, born.month, born.day)

    private fun leap(year: Int) = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
}
