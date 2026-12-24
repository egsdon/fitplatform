package io.fitplatform.shared.trophies

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.Dates
import io.fitplatform.shared.Hours
import io.fitplatform.shared.UiText
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.progress.YearFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.count_weeks
import io.fitplatform.shared.resources.runs_count
import io.fitplatform.shared.resources.trophies_count
import io.fitplatform.shared.resources.trophy_best
import io.fitplatform.shared.resources.trophy_christmas
import io.fitplatform.shared.resources.trophy_christmas_text
import io.fitplatform.shared.resources.trophy_climb
import io.fitplatform.shared.resources.trophy_climb_text
import io.fitplatform.shared.resources.trophy_comeback
import io.fitplatform.shared.resources.trophy_comeback_text
import io.fitplatform.shared.resources.trophy_days
import io.fitplatform.shared.resources.trophy_days_count
import io.fitplatform.shared.resources.trophy_days_text
import io.fitplatform.shared.resources.trophy_double
import io.fitplatform.shared.resources.trophy_double_text
import io.fitplatform.shared.resources.trophy_early_bird
import io.fitplatform.shared.resources.trophy_early_bird_text
import io.fitplatform.shared.resources.trophy_everest
import io.fitplatform.shared.resources.trophy_everest_text
import io.fitplatform.shared.resources.trophy_five_k
import io.fitplatform.shared.resources.trophy_five_k_text
import io.fitplatform.shared.resources.trophy_friday_13
import io.fitplatform.shared.resources.trophy_friday_13_text
import io.fitplatform.shared.resources.trophy_half
import io.fitplatform.shared.resources.trophy_half_text
import io.fitplatform.shared.resources.trophy_halloween
import io.fitplatform.shared.resources.trophy_halloween_text
import io.fitplatform.shared.resources.trophy_longest_day
import io.fitplatform.shared.resources.trophy_longest_day_text
import io.fitplatform.shared.resources.trophy_lunch
import io.fitplatform.shared.resources.trophy_lunch_text
import io.fitplatform.shared.resources.trophy_marathon
import io.fitplatform.shared.resources.trophy_marathon_text
import io.fitplatform.shared.resources.trophy_month
import io.fitplatform.shared.resources.trophy_month_text
import io.fitplatform.shared.resources.trophy_months_12
import io.fitplatform.shared.resources.trophy_months_12_text
import io.fitplatform.shared.resources.trophy_new_5k
import io.fitplatform.shared.resources.trophy_new_5k_text
import io.fitplatform.shared.resources.trophy_new_year
import io.fitplatform.shared.resources.trophy_new_year_text
import io.fitplatform.shared.resources.trophy_night_owl
import io.fitplatform.shared.resources.trophy_night_owl_text
import io.fitplatform.shared.resources.trophy_places
import io.fitplatform.shared.resources.trophy_places_text
import io.fitplatform.shared.resources.trophy_runs
import io.fitplatform.shared.resources.trophy_runs_10
import io.fitplatform.shared.resources.trophy_runs_10_text
import io.fitplatform.shared.resources.trophy_runs_500
import io.fitplatform.shared.resources.trophy_runs_500_text
import io.fitplatform.shared.resources.trophy_runs_text
import io.fitplatform.shared.resources.trophy_streets_50
import io.fitplatform.shared.resources.trophy_streets_50_text
import io.fitplatform.shared.resources.trophy_ten_k
import io.fitplatform.shared.resources.trophy_ten_k_text
import io.fitplatform.shared.resources.trophy_thirty_k
import io.fitplatform.shared.resources.trophy_thirty_k_text
import io.fitplatform.shared.resources.trophy_total
import io.fitplatform.shared.resources.trophy_total_text
import io.fitplatform.shared.resources.trophy_town_10
import io.fitplatform.shared.resources.trophy_town_50
import io.fitplatform.shared.resources.trophy_town_95
import io.fitplatform.shared.resources.trophy_town_text
import io.fitplatform.shared.resources.trophy_two_hours
import io.fitplatform.shared.resources.trophy_two_hours_text
import io.fitplatform.shared.resources.trophy_valentine
import io.fitplatform.shared.resources.trophy_valentine_text
import io.fitplatform.shared.resources.trophy_weekend
import io.fitplatform.shared.resources.trophy_weekend_text
import io.fitplatform.shared.resources.trophy_weeks
import io.fitplatform.shared.resources.trophy_weeks_52
import io.fitplatform.shared.resources.trophy_weeks_52_text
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
        TrophyKind.FIVE_K -> uiText(Res.string.trophy_five_k)
        TrophyKind.THIRTY_K -> uiText(Res.string.trophy_thirty_k)
        TrophyKind.EVEREST -> uiText(Res.string.trophy_everest)
        TrophyKind.LUNCH -> uiText(Res.string.trophy_lunch)
        TrophyKind.VALENTINE -> uiText(Res.string.trophy_valentine)
        TrophyKind.LONGEST_DAY -> uiText(Res.string.trophy_longest_day)
        TrophyKind.HALLOWEEN -> uiText(Res.string.trophy_halloween)
        TrophyKind.FRIDAY_13 -> uiText(Res.string.trophy_friday_13)
        TrophyKind.WEEKEND -> uiText(Res.string.trophy_weekend)
        TrophyKind.DOUBLE -> uiText(Res.string.trophy_double)
        TrophyKind.WEEKS_52 -> uiText(Res.string.trophy_weeks_52)
        TrophyKind.MONTHS_12 -> uiText(Res.string.trophy_months_12)
        TrophyKind.RUNS_10 -> uiText(Res.string.trophy_runs_10)
        TrophyKind.RUNS_500 -> uiText(Res.string.trophy_runs_500)
        TrophyKind.MONTH_200 -> uiText(Res.string.trophy_month, ActivityFormat.distanceUnit(200, units))
        TrophyKind.TOTAL_5000 -> uiText(Res.string.trophy_total, YearFormat.distance(5000 * perUnit(units), units))
        TrophyKind.COMEBACK -> uiText(Res.string.trophy_comeback)
        TrophyKind.PLACES_5 -> uiText(Res.string.trophy_places)
        TrophyKind.NEW_5K -> uiText(Res.string.trophy_new_5k)
        TrophyKind.STREETS_50 -> uiText(Res.string.trophy_streets_50)
        TrophyKind.TOWN_10 -> uiText(Res.string.trophy_town_10)
        TrophyKind.TOWN_50 -> uiText(Res.string.trophy_town_50)
        TrophyKind.TOWN_95 -> uiText(Res.string.trophy_town_95)
    }

    /** What earns it. */
    fun text(kind: TrophyKind, units: UnitSystem): UiText = when (kind) {
        TrophyKind.TEN_K -> uiText(Res.string.trophy_ten_k_text)
        TrophyKind.HALF -> uiText(Res.string.trophy_half_text)
        TrophyKind.MARATHON -> uiText(Res.string.trophy_marathon_text)
        TrophyKind.TWO_HOURS -> uiText(Res.string.trophy_two_hours_text)
        TrophyKind.CLIMB -> uiText(Res.string.trophy_climb_text, ActivityFormat.elevation(500.0, units)!!)
        TrophyKind.EARLY_BIRD -> uiText(Res.string.trophy_early_bird_text, Hours.full(6))
        TrophyKind.NIGHT_OWL -> uiText(Res.string.trophy_night_owl_text, Hours.full(21))
        TrophyKind.CHRISTMAS -> uiText(Res.string.trophy_christmas_text)
        TrophyKind.NEW_YEAR -> uiText(Res.string.trophy_new_year_text)
        TrophyKind.DAYS_7 -> uiText(Res.string.trophy_days_text)
        TrophyKind.WEEKS_12 -> uiText(Res.string.trophy_weeks_text)
        TrophyKind.MONTH_100 -> uiText(Res.string.trophy_month_text, ActivityFormat.distanceUnit(100, units))
        TrophyKind.YEAR_1000 -> uiText(Res.string.trophy_year_text, ActivityFormat.distanceUnit(1000, units))
        TrophyKind.RUNS_100 -> uiText(Res.string.trophy_runs_text)
        TrophyKind.FIVE_K -> uiText(Res.string.trophy_five_k_text)
        TrophyKind.THIRTY_K -> uiText(Res.string.trophy_thirty_k_text)
        TrophyKind.EVEREST -> uiText(Res.string.trophy_everest_text, ActivityFormat.elevation(TrophyMath.EVEREST_M, units)!!)
        TrophyKind.LUNCH -> uiText(Res.string.trophy_lunch_text, Hours.full(12), Hours.full(14))
        TrophyKind.VALENTINE -> uiText(Res.string.trophy_valentine_text)
        TrophyKind.LONGEST_DAY -> uiText(Res.string.trophy_longest_day_text)
        TrophyKind.HALLOWEEN -> uiText(Res.string.trophy_halloween_text)
        TrophyKind.FRIDAY_13 -> uiText(Res.string.trophy_friday_13_text)
        TrophyKind.WEEKEND -> uiText(Res.string.trophy_weekend_text)
        TrophyKind.DOUBLE -> uiText(Res.string.trophy_double_text)
        TrophyKind.WEEKS_52 -> uiText(Res.string.trophy_weeks_52_text)
        TrophyKind.MONTHS_12 -> uiText(Res.string.trophy_months_12_text)
        TrophyKind.RUNS_10 -> uiText(Res.string.trophy_runs_10_text)
        TrophyKind.RUNS_500 -> uiText(Res.string.trophy_runs_500_text)
        TrophyKind.MONTH_200 -> uiText(Res.string.trophy_month_text, ActivityFormat.distanceUnit(200, units))
        TrophyKind.TOTAL_5000 -> uiText(Res.string.trophy_total_text, YearFormat.distance(5000 * perUnit(units), units))
        TrophyKind.COMEBACK -> uiText(Res.string.trophy_comeback_text)
        TrophyKind.PLACES_5 -> uiText(Res.string.trophy_places_text)
        TrophyKind.NEW_5K -> uiText(Res.string.trophy_new_5k_text, ActivityFormat.distanceRound(5_000.0, units)!!)
        TrophyKind.STREETS_50 -> uiText(Res.string.trophy_streets_50_text)
        TrophyKind.TOWN_10, TrophyKind.TOWN_50, TrophyKind.TOWN_95 -> uiText(Res.string.trophy_town_text, percent(kind.ofTown!!))
    }

    /** Under its badge: the day it was earned, or the best so far; what earns it where there is no "so far". */
    fun under(t: Trophy, units: UnitSystem, thisYear: Int): UiText {
        t.on?.let { return Dates.dayMonthIn(it, thisYear) }
        if (t.best <= 0.0) return text(t.kind, units)
        val best: UiText = when (t.kind) {
            TrophyKind.NEW_5K, TrophyKind.FIVE_K, TrophyKind.TEN_K, TrophyKind.HALF, TrophyKind.THIRTY_K, TrophyKind.MARATHON, TrophyKind.MONTH_100, TrophyKind.MONTH_200, TrophyKind.YEAR_1000 ->
                ActivityFormat.distanceRound(t.best, units) ?: return text(t.kind, units)
            TrophyKind.TWO_HOURS -> TrainingFormat.hoursMinutes(t.best.roundToInt())
            TrophyKind.CLIMB -> ActivityFormat.elevation(t.best, units)!!
            TrophyKind.DAYS_7 -> UiText.Counted(Res.plurals.trophy_days_count, t.best.roundToInt())
            TrophyKind.WEEKS_12, TrophyKind.WEEKS_52 -> UiText.Counted(Res.plurals.count_weeks, t.best.roundToInt())
            TrophyKind.MONTHS_12 -> uiText(Res.string.trophies_count, t.best.roundToInt(), t.goal.roundToInt())
            // These only grow: how far, not the best.
            TrophyKind.RUNS_10, TrophyKind.RUNS_100, TrophyKind.RUNS_500 -> return UiText.Counted(Res.plurals.runs_count, t.best.roundToInt())
            TrophyKind.TOWN_10, TrophyKind.TOWN_50, TrophyKind.TOWN_95 -> return UiText.Plain(percent(t.best / t.goal * t.kind.ofTown!!))
            TrophyKind.PLACES_5, TrophyKind.STREETS_50 -> return uiText(Res.string.trophies_count, t.best.roundToInt(), t.goal.roundToInt())
            TrophyKind.EVEREST -> return ActivityFormat.elevation(t.best, units)!!
            TrophyKind.TOTAL_5000 -> return YearFormat.distance(t.best, units)
            else -> return text(t.kind, units)
        }
        return uiText(Res.string.trophy_best, best)
    }

    private fun percent(share: Double) = "${(share * 100).toInt()}%"

    private fun perUnit(units: UnitSystem) = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
}
