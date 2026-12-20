package io.fitplatform.contracts.api.progress

import io.fitplatform.contracts.api.activity.PersonalRecordDto
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Your progress over [weeks] weeks, for the Progress tab. Volumes are MEASURED: sums of what runs recorded. Pace,
 * load, fitness, fatigue, form, the VO2max estimate and predictions are CALCULATED, each by the method named.
 * Nothing is filled in: what can't be known is null or empty, and [notes] say why.
 */
@Serializable
data class ProgressDto(
    /** Today, in your time zone. The last week is this one, so far. */
    val asOf: LocalDate,
    /** Oldest first, a Monday each, the last one this week. */
    val weeks: List<ProgressWeekDto>,
    val consistency: ConsistencyDto,
    /** Daily, over the same weeks up to today; empty without activities that have a load. Method [LOAD_METHOD]. */
    val load: List<LoadPointDto>,
    /** Week by week, the VO2max the best effort of the 12 weeks before implies; a week with none has no point. */
    val vo2max: List<Vo2maxPointDto>,
    /** Garmin's own VO2max, which comes from your watch; null when Garmin has sent none. [vo2max] stays this app's estimate. */
    val garminVo2max: GarminVo2maxDto? = null,
    /** Race times the current VO2max estimate predicts; empty without one. Method [FITNESS_METHOD]. */
    val predictions: List<PredictionDto>,
    /** Where the current estimate comes from, e.g. "From your fastest 5 km in a run, on 2026-12-13." */
    val predictionSource: String? = null,
    /** Your fastest efforts of all time, by distance, in runs measured outdoors with GPS. MEASURED. */
    val records: List<PersonalRecordDto>,
    /** Why something is missing or partial, keyed by what: `load`, `vo2max`, `predictions`, `weeks`. */
    val notes: Map<String, String> = emptyMap(),
    /** Some of these numbers come from activities recorded on Garmin devices, which the screen says (Garmin's terms). */
    val garminSourced: Boolean = false,
) {
    companion object {
        const val LOAD_METHOD = "exponential-average-42d-7d"
        const val FITNESS_METHOD = "daniels-gilbert"
        val RANGES = listOf(12, 26, 52)
    }
}

@Serializable
data class ProgressWeekDto(
    val startsOn: LocalDate,
    val runs: Int,
    /** Running time, of the runs that recorded it. */
    val seconds: Double,
    /** Running distance, of the runs that recorded it. */
    val meters: Double,
    /** Time over distance of the runs that have both; null without one. CALCULATED. */
    val paceSecondsPerKm: Double? = null,
    /** Runs left out of [seconds] or [meters] because they lack one. */
    val incomplete: Int = 0,
    /** Sum of the Edwards loads of all activities this week, any sport; null when none has a load. CALCULATED. */
    val load: Double? = null,
)

@Serializable
data class ConsistencyDto(
    /** Of the full weeks: this week isn't over. */
    val weeksWithRunning: Int,
    val fullWeeks: Int,
    /** Weeks in a row with running, up to last week, and this week too if it has a run. */
    val currentStreakWeeks: Int,
    val longestStreakWeeks: Int,
)

@Serializable
data class LoadPointDto(val date: LocalDate, val fitness: Double, val fatigue: Double, val form: Double)

@Serializable
data class Vo2maxPointDto(
    /** The Monday of the week; the estimate is as of its last day (or today, for this week). */
    val weekOf: LocalDate,
    val vo2max: Double,
)

/** The VO2max Garmin works out from your runs, for running. As Garmin sent it. */
@Serializable
data class GarminVo2maxDto(
    /** The newest one, as the whole number Garmin gives. */
    val value: Int,
    /** The same with decimals; null when Garmin sent only the whole number. */
    val precise: Double? = null,
    /** The day it is of. */
    val on: LocalDate,
    /**
     * Week by week, the newest one of at most 12 weeks before the week's end, with decimals where Garmin sent them; a
     * week with none has no point.
     */
    val weeks: List<Vo2maxPointDto>,
)

@Serializable
data class PredictionDto(val distanceMeters: Double, val seconds: Int)
