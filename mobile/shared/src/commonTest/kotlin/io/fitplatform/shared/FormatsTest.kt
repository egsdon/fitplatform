package io.fitplatform.shared

import io.fitplatform.shared.progress.ProgressFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month

/** The words the format objects use, from formats.xml: in the right order, and numbers written as a language writes them. */
class FormatsTest {

    @Test
    fun monthsAndWeekdaysAreInOrder() {
        assertEquals(
            listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"),
            Month.entries.map { Dates.month(it).english() },
        )
        assertEquals(
            listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
            Month.entries.map { Dates.shortMonth(it).english() },
        )
        assertEquals(
            listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
            DayOfWeek.entries.map { Dates.weekday(it).english() },
        )
        assertEquals(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"), DayOfWeek.entries.map { Dates.shortWeekday(it).english() })
    }

    @Test
    fun numbersTakeTheLanguagesDecimalPoint() {
        assertEquals("5.20", UiText.Number("5.20").english())
        assertEquals("12", UiText.Number("12").english())
        assertEquals("3\u00A0h\u00A020\u00A0min", UiText.NoBreak(UiText.Plain("3 h 20 min")).english())
    }

    @Test
    fun rangesCountInWeeksMonthsAndYears() {
        assertEquals("12 weeks", ProgressFormat.rangeLabel(12).english())
        assertEquals("6 months", ProgressFormat.rangeLabel(26).english())
        assertEquals("1 year", ProgressFormat.rangeLabel(52).english())
    }
}
