package io.fitplatform.shared.trophies

import androidx.compose.ui.graphics.vector.ImageVector
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.shared.Dates
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.trophy_best
import io.fitplatform.shared.resources.trophy_christmas
import io.fitplatform.shared.resources.trophy_christmas_text
import io.fitplatform.shared.resources.trophy_climb
import io.fitplatform.shared.resources.trophy_climb_text
import io.fitplatform.shared.resources.trophy_days
import io.fitplatform.shared.resources.trophy_days_count
import io.fitplatform.shared.resources.trophy_days_text
import io.fitplatform.shared.resources.trophy_early_bird
import io.fitplatform.shared.resources.trophy_early_bird_text
import io.fitplatform.shared.resources.trophy_half
import io.fitplatform.shared.resources.trophy_half_text
import io.fitplatform.shared.resources.trophy_marathon
import io.fitplatform.shared.resources.trophy_marathon_text
import io.fitplatform.shared.resources.trophy_month
import io.fitplatform.shared.resources.trophy_month_text
import io.fitplatform.shared.resources.trophy_new_year
import io.fitplatform.shared.resources.trophy_new_year_text
import io.fitplatform.shared.resources.trophy_night_owl
import io.fitplatform.shared.resources.trophy_night_owl_text
import io.fitplatform.shared.resources.trophy_runs
import io.fitplatform.shared.resources.trophy_runs_text
import io.fitplatform.shared.resources.trophy_ten_k
import io.fitplatform.shared.resources.trophy_ten_k_text
import io.fitplatform.shared.resources.trophy_two_hours
import io.fitplatform.shared.resources.trophy_two_hours_text
import io.fitplatform.shared.resources.trophy_weeks
import io.fitplatform.shared.resources.trophy_weeks_text
import io.fitplatform.shared.resources.trophy_year
import io.fitplatform.shared.resources.trophy_year_text
import io.fitplatform.shared.uiText
import kotlin.math.roundToInt

/** What a trophy is called, what earns it and what its badge shows. */
object TrophyWords {
    fun title(kind: TrophyKind, units: UnitSystem): UiText = when (kind) {
        TrophyKind.TEN_K -> uiText(Res.string.trophy_ten_k)
        TrophyKind.HALF -> uiText(Res.string.trophy_half)
        TrophyKind.MARATHON -> uiText(Res.string.trophy_marathon)
        TrophyKind.TWO_HOURS -> uiText(Res.string.trophy_two_hours)
        TrophyKind.CLIMB -> uiText(Res.string.trophy_climb)
        TrophyKind.EARLY_BIRD -> uiText(Res.string.trophy_early_bird)
        TrophyKind.NIGHT_OWL -> uiText(Res.string.trophy_night_owl)
        TrophyKind.CHRISTMAS -> uiText(Res.string.trophy_christmas)
        TrophyKind.NEW_YEAR -> uiText(Res.string.trophy_new_year)
        TrophyKind.DAYS_7 -> uiText(Res.string.trophy_days)
        TrophyKind.WEEKS_12 -> uiText(Res.string.trophy_weeks)
        TrophyKind.MONTH_100 -> uiText(Res.string.trophy_month, ActivityFormat.distanceUnit(100, units))
        TrophyKind.YEAR_1000 -> uiText(Res.string.trophy_year, ActivityFormat.distanceUnit(1000, units))
        TrophyKind.RUNS_100 -> uiText(Res.string.trophy_runs)
    }

    /** What earns it. */
    fun text(kind: TrophyKind, units: UnitSystem): UiText = when (kind) {
        TrophyKind.TEN_K -> uiText(Res.string.trophy_ten_k_text)
        TrophyKind.HALF -> uiText(Res.string.trophy_half_text)
        TrophyKind.MARATHON -> uiText(Res.string.trophy_marathon_text)
        TrophyKind.TWO_HOURS -> uiText(Res.string.trophy_two_hours_text)
        TrophyKind.CLIMB -> uiText(Res.string.trophy_climb_text, ActivityFormat.elevation(500.0, units)!!)
        TrophyKind.EARLY_BIRD -> uiText(Res.string.trophy_early_bird_text)
        TrophyKind.NIGHT_OWL -> uiText(Res.string.trophy_night_owl_text)
        TrophyKind.CHRISTMAS -> uiText(Res.string.trophy_christmas_text)
        TrophyKind.NEW_YEAR -> uiText(Res.string.trophy_new_year_text)
        TrophyKind.DAYS_7 -> uiText(Res.string.trophy_days_text)
        TrophyKind.WEEKS_12 -> uiText(Res.string.trophy_weeks_text)
        TrophyKind.MONTH_100 -> uiText(Res.string.trophy_month_text, ActivityFormat.distanceUnit(100, units))
        TrophyKind.YEAR_1000 -> uiText(Res.string.trophy_year_text, ActivityFormat.distanceUnit(1000, units))
        TrophyKind.RUNS_100 -> uiText(Res.string.trophy_runs_text)
    }

    /** Under its badge: the day it was earned, or the best so far; what earns it where there is no "so far". */
    fun under(t: Trophy, units: UnitSystem, thisYear: Int): UiText {
        t.on?.let { return if (it.year == thisYear) Dates.dayMonth(it) else Dates.dayMonthYear(it) }
        if (t.best <= 0.0) return text(t.kind, units)
        val best: UiText = when (t.kind) {
            TrophyKind.TEN_K, TrophyKind.HALF, TrophyKind.MARATHON, TrophyKind.MONTH_100, TrophyKind.YEAR_1000 ->
                ActivityFormat.distanceRound(t.best, units) ?: return text(t.kind, units)
            TrophyKind.TWO_HOURS -> TrainingFormat.hoursMinutes(t.best.roundToInt())
            TrophyKind.CLIMB -> ActivityFormat.elevation(t.best, units)!!
            TrophyKind.DAYS_7 -> UiText.Counted(Res.plurals.trophy_days_count, t.best.roundToInt())
            TrophyKind.WEEKS_12 -> UiText.Counted(Res.plurals.count_weeks, t.best.roundToInt())
            TrophyKind.RUNS_100 -> return UiText.Counted(Res.plurals.runs_count, t.best.roundToInt())
            else -> return text(t.kind, units)
        }
        return uiText(Res.string.trophy_best, best)
    }

    /** The badge's few characters, or null where it shows [icon] instead. */
    fun mark(kind: TrophyKind): String? = when (kind) {
        TrophyKind.TEN_K -> "10K"
        TrophyKind.HALF -> "21.1"
        TrophyKind.MARATHON -> "42.2"
        TrophyKind.TWO_HOURS -> "2h"
        TrophyKind.CHRISTMAS -> "25.12"
        TrophyKind.NEW_YEAR -> "1.1"
        TrophyKind.DAYS_7 -> "7"
        TrophyKind.WEEKS_12 -> "12"
        TrophyKind.MONTH_100 -> "100"
        TrophyKind.YEAR_1000 -> "1000"
        TrophyKind.RUNS_100 -> "×100"
        TrophyKind.CLIMB, TrophyKind.EARLY_BIRD, TrophyKind.NIGHT_OWL -> null
    }

    fun icon(kind: TrophyKind): ImageVector = when (kind) {
        TrophyKind.EARLY_BIRD -> FitIcons.Sun
        TrophyKind.NIGHT_OWL -> FitIcons.Moon
        TrophyKind.CLIMB -> FitIcons.Mountain
        else -> FitIcons.Medal
    }

}
