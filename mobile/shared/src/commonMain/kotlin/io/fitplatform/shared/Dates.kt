package io.fitplatform.shared

import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.date_day_month
import io.fitplatform.shared.resources.date_day_month_year
import io.fitplatform.shared.resources.date_month_year
import io.fitplatform.shared.resources.date_range
import io.fitplatform.shared.resources.date_range_in_month
import io.fitplatform.shared.resources.date_weekday_day_month
import io.fitplatform.shared.resources.date_weekday_day_month_year
import io.fitplatform.shared.resources.month_april
import io.fitplatform.shared.resources.month_august
import io.fitplatform.shared.resources.month_december
import io.fitplatform.shared.resources.month_february
import io.fitplatform.shared.resources.month_january
import io.fitplatform.shared.resources.month_july
import io.fitplatform.shared.resources.month_june
import io.fitplatform.shared.resources.month_march
import io.fitplatform.shared.resources.month_may
import io.fitplatform.shared.resources.month_november
import io.fitplatform.shared.resources.month_october
import io.fitplatform.shared.resources.month_september
import io.fitplatform.shared.resources.month_short_april
import io.fitplatform.shared.resources.month_short_august
import io.fitplatform.shared.resources.month_short_december
import io.fitplatform.shared.resources.month_short_february
import io.fitplatform.shared.resources.month_short_january
import io.fitplatform.shared.resources.month_short_july
import io.fitplatform.shared.resources.month_short_june
import io.fitplatform.shared.resources.month_short_march
import io.fitplatform.shared.resources.month_short_may
import io.fitplatform.shared.resources.month_short_november
import io.fitplatform.shared.resources.month_short_october
import io.fitplatform.shared.resources.month_short_september
import io.fitplatform.shared.resources.weekday_friday
import io.fitplatform.shared.resources.weekday_monday
import io.fitplatform.shared.resources.weekday_saturday
import io.fitplatform.shared.resources.weekday_short_friday
import io.fitplatform.shared.resources.weekday_short_monday
import io.fitplatform.shared.resources.weekday_short_saturday
import io.fitplatform.shared.resources.weekday_short_sunday
import io.fitplatform.shared.resources.weekday_short_thursday
import io.fitplatform.shared.resources.weekday_short_tuesday
import io.fitplatform.shared.resources.weekday_short_wednesday
import io.fitplatform.shared.resources.weekday_sunday
import io.fitplatform.shared.resources.weekday_thursday
import io.fitplatform.shared.resources.weekday_tuesday
import io.fitplatform.shared.resources.weekday_wednesday
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import org.jetbrains.compose.resources.StringResource

/** Dates as text, from the patterns and names in formats.xml. */
object Dates {
    fun month(month: Month): UiText = uiText(MONTHS[month.ordinal])

    fun shortMonth(month: Month): UiText = uiText(SHORT_MONTHS[month.ordinal])

    fun weekday(day: DayOfWeek): UiText = uiText(WEEKDAYS[day.ordinal])

    fun shortWeekday(day: DayOfWeek): UiText = uiText(SHORT_WEEKDAYS[day.ordinal])

    /** "Wed 9 Dec", with the year when it isn't [thisYear]. */
    fun date(date: LocalDate, thisYear: Int? = null): UiText =
        if (thisYear != null && date.year != thisYear) {
            uiText(Res.string.date_weekday_day_month_year, shortWeekday(date.dayOfWeek), date.day, shortMonth(date.month), date.year)
        } else {
            uiText(Res.string.date_weekday_day_month, shortWeekday(date.dayOfWeek), date.day, shortMonth(date.month))
        }

    /** "1 Dec". */
    fun dayMonth(date: LocalDate): UiText = uiText(Res.string.date_day_month, date.day, shortMonth(date.month))

    /** "13 Dec 2026". */
    fun dayMonthYear(date: LocalDate): UiText = uiText(Res.string.date_day_month_year, date.day, shortMonth(date.month), date.year)

    /** "December 2026". */
    fun monthYear(date: LocalDate): UiText = uiText(Res.string.date_month_year, month(date.month), date.year)

    /** "7–13 Dec", "29 Dec – 4 Jan", or with years when they differ. */
    fun range(start: LocalDate, end: LocalDate): UiText = when {
        start.year != end.year -> uiText(Res.string.date_range, dayMonthYear(start), dayMonthYear(end))
        start.month != end.month -> uiText(Res.string.date_range, dayMonth(start), dayMonth(end))
        else -> uiText(Res.string.date_range_in_month, start.day, end.day, shortMonth(end.month))
    }

    private val MONTHS: List<StringResource> = listOf(
        Res.string.month_january, Res.string.month_february, Res.string.month_march, Res.string.month_april,
        Res.string.month_may, Res.string.month_june, Res.string.month_july, Res.string.month_august,
        Res.string.month_september, Res.string.month_october, Res.string.month_november, Res.string.month_december,
    )

    private val SHORT_MONTHS: List<StringResource> = listOf(
        Res.string.month_short_january, Res.string.month_short_february, Res.string.month_short_march,
        Res.string.month_short_april, Res.string.month_short_may, Res.string.month_short_june,
        Res.string.month_short_july, Res.string.month_short_august, Res.string.month_short_september,
        Res.string.month_short_october, Res.string.month_short_november, Res.string.month_short_december,
    )

    /** Monday first, as [DayOfWeek] is. */
    private val WEEKDAYS: List<StringResource> = listOf(
        Res.string.weekday_monday, Res.string.weekday_tuesday, Res.string.weekday_wednesday, Res.string.weekday_thursday,
        Res.string.weekday_friday, Res.string.weekday_saturday, Res.string.weekday_sunday,
    )

    private val SHORT_WEEKDAYS: List<StringResource> = listOf(
        Res.string.weekday_short_monday, Res.string.weekday_short_tuesday, Res.string.weekday_short_wednesday,
        Res.string.weekday_short_thursday, Res.string.weekday_short_friday, Res.string.weekday_short_saturday,
        Res.string.weekday_short_sunday,
    )
}
