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
    /** Garmin's fitness age, the newest it has; null when it has none. */
    val garminFitnessAge: GarminFitnessAgeDto? = null,
    /** Garmin's predicted race times, as you set them, shortest first; empty until you do. */
    val garminPredictions: List<GarminPredictionDto> = emptyList(),
    /** Older apps read this app's own predictions here. It predicts none now: always empty. */
    val predictions: List<PredictionDto> = emptyList(),
    /** Older apps: where those predictions came from. Always null now. */
    val predictionSource: String? = null,
    /** Your fastest efforts of all time, by distance, in runs measured outdoors with GPS. MEASURED. */
    val records: List<PersonalRecordDto>,
    /** Why something is missing or partial, keyed by what: `load`, `vo2max`, `weeks`. */
    val notes: Map<String, String> = emptyMap(),
    /** Some of these numbers come from activities recorded on Garmin devices, which the screen says (Garmin's terms). */
    val garminSourced: Boolean = false,
    /** Garmin's sleep, HRV, resting heart rate, Body Battery and weight; null when Garmin has sent none of them. */
    val recovery: RecoveryDto? = null,
    /** How fast your easy runs were, month by month; null until two months can be compared. */
    val easyPace: EasyPaceDto? = null,
) {
    companion object {
        const val LOAD_METHOD = "exponential-average-42d-7d"
        const val FITNESS_METHOD = "daniels-gilbert"
        val RANGES = listOf(12, 26, 52)

        /** What race times are predicted for, in meters: 5 km, 10 km, half marathon and marathon. */
        val PREDICTED = listOf(5_000.0, 10_000.0, 21_097.5, 42_195.0)
    }

    /** What you would run now, by Garmin's times as you set them; empty until you do. */
    val timesNow: List<PredictionDto>
        get() = PREDICTED.mapNotNull { d -> garminPredictions.firstOrNull { it.distanceMeters == d }?.let { PredictionDto(d, it.seconds) } }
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

/** How fit Garmin says you are, as an age: [value] as Garmin sent it, and the [age] it compared it to. */
@Serializable
data class GarminFitnessAgeDto(val value: Double, val age: Int? = null)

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

/** A race time Garmin predicts. Garmin shows it on the watch but doesn't send it to apps, so it is what you copied from there. */
@Serializable
data class GarminPredictionDto(
    /** One of [ProgressDto.PREDICTED]. */
    val distanceMeters: Double,
    val seconds: Int,
    /** The day you set it, in your time zone: Garmin's own may have changed since. */
    val on: LocalDate,
)

/** Sets Garmin's predicted time for one distance; without [seconds] it is taken away. */
@Serializable
data class SetGarminPredictionRequest(val distanceMeters: Double, val seconds: Int? = null)

/** All of them after a change, shortest first. */
@Serializable
data class GarminPredictionsDto(val times: List<GarminPredictionDto>)

/**
 * Garmin's own health numbers, as your watch measured and Garmin worked them out: nothing here is this app's
 * estimate. What Garmin hasn't sent is null.
 */
@Serializable
data class RecoveryDto(
    /** The newest night Garmin has, if it ended today or yesterday. */
    val lastNight: NightDto? = null,
    /** Today's Body Battery as Garmin last had it (5 to 100), and today's highest. */
    val bodyBattery: Int? = null,
    val bodyBatteryHigh: Int? = null,
    /** Today's resting heart rate, or yesterday's. */
    val restingHr: Int? = null,
    /** The newest weight, and its day. */
    val weightKg: Double? = null,
    val weightOn: LocalDate? = null,
    /** Today's steps so far and the day's goal, as Garmin last had them. */
    val steps: Int? = null,
    val stepGoal: Int? = null,
    /** Today's average stress level so far, 0 to 100. */
    val stress: Int? = null,
    /**
     * This week's intensity minutes so far, a vigorous minute counted twice, from the first day of Garmin's week (as
     * the watch counts them), and Garmin's weekly goal.
     */
    val intensityMinutes: Int? = null,
    val intensityGoal: Int? = null,
    /** The same weeks as [ProgressDto.weeks]: averages of the days Garmin has, null for a week without any. */
    val weeks: List<RecoveryWeekDto> = emptyList(),
)

/** One night, filed under the morning it ended. Seconds; [sleepScore] 0 to 100; HRV in milliseconds. */
@Serializable
data class NightDto(
    val date: LocalDate,
    val sleepSeconds: Int? = null,
    val deepSeconds: Int? = null,
    val lightSeconds: Int? = null,
    val remSeconds: Int? = null,
    val awakeSeconds: Int? = null,
    val sleepScore: Int? = null,
    val hrv: Int? = null,
    /** Garmin's HRV status: BALANCED, UNBALANCED, LOW or POOR. */
    val hrvStatus: String? = null,
    /** Garmin's balanced range for you, in milliseconds. */
    val hrvLow: Int? = null,
    val hrvHigh: Int? = null,
)

@Serializable
data class RecoveryWeekDto(
    val startsOn: LocalDate,
    val sleepSeconds: Int? = null,
    val sleepScore: Int? = null,
    val hrv: Int? = null,
    val restingHr: Int? = null,
    val bodyBatteryHigh: Int? = null,
    /** The week's last weight. */
    val weightKg: Double? = null,
    /** Steps a day, and stress (0 to 100). */
    val steps: Int? = null,
    val stress: Int? = null,
    /** The week's intensity minutes, Monday to Sunday, a vigorous minute counted twice. */
    val intensityMinutes: Int? = null,
)

/**
 * The pace you ran at one easy heart rate, [fromBpm] to [untilBpm] (your zone 2 now, for every month), over the last 12
 * months. CALCULATED from measured heart rate and speed. A month with too little easy running has no point.
 */
@Serializable
data class EasyPaceDto(val fromBpm: Int, val untilBpm: Int, val months: List<EasyPaceMonthDto>)

/** [month] is its first day, [secondsPerKm] the middle pace of its easy [runs]. Oldest first in [EasyPaceDto.months]. */
@Serializable
data class EasyPaceMonthDto(val month: LocalDate, val secondsPerKm: Int, val runs: Int)
