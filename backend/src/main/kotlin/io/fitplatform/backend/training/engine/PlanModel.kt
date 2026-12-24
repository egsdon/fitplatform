package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

private const val MIN = 60
private const val HOUR = 3600

/**
 * What a plan trains for, with the limits the generator holds to for it.
 * [peakCapSeconds] is the most weekly running time a plan builds to (a runner already doing more keeps their
 * volume); [recommendedPeakSeconds] is the peak below which the plan warns that it is light for the goal.
 */
enum class PlanGoal(
    val raceMeters: Int?,
    val minWeeks: Int,
    val taperWeeks: Int,
    val longRunCapSeconds: Int,
    val peakCapSeconds: Int,
    val recommendedPeakSeconds: Int?,
    val recommendedLongRunSeconds: Int?,
) {
    /** From not running to 5 km, by running and walking in turns: [FirstFiveK] has its weeks, the limits here are not used. */
    FIRST_FIVE_K(null, minWeeks = 9, taperWeeks = 0, longRunCapSeconds = 40 * MIN, peakCapSeconds = 2 * HOUR, null, null),
    FIVE_K(5000, minWeeks = 4, taperWeeks = 1, longRunCapSeconds = 90 * MIN, peakCapSeconds = 5 * HOUR, 150 * MIN, 50 * MIN),
    TEN_K(10_000, minWeeks = 5, taperWeeks = 2, longRunCapSeconds = 105 * MIN, peakCapSeconds = 6 * HOUR, 3 * HOUR, 60 * MIN),
    HALF_MARATHON(21_097, minWeeks = 8, taperWeeks = 2, longRunCapSeconds = 130 * MIN, peakCapSeconds = 7 * HOUR, 4 * HOUR, 90 * MIN),
    MARATHON(42_195, minWeeks = 12, taperWeeks = 3, longRunCapSeconds = 3 * HOUR, peakCapSeconds = 9 * HOUR, 5 * HOUR, 150 * MIN),

    /** No race: a block of steady building with recovery weeks. */
    GENERAL_FITNESS(null, minWeeks = 4, taperWeeks = 0, longRunCapSeconds = 90 * MIN, peakCapSeconds = 5 * HOUR, null, null),
    ;

    val isRace: Boolean get() = raceMeters != null
}

/**
 * Everything the generator decides from. The backend fills the measured parts from the user's activities
 * (recent volume, longest run, best efforts, zone paces) and the rest from the request and profile.
 */
data class PlanInputs(
    val goal: PlanGoal,
    /** The first day that may have a workout. */
    val startDate: LocalDate,
    /** Race goals: the race, the plan's last day. */
    val raceDate: LocalDate? = null,
    /** General fitness: how many weeks (counted from the Monday of the start week). */
    val weeks: Int? = null,
    /** Average running time per week over recent weeks. */
    val currentWeeklySeconds: Int,
    /** Longest single run in recent weeks. */
    val longestRecentRunSeconds: Int,
    val runDaysPerWeek: Int,
    /** Never scheduled for training. A race may still fall on one. */
    val restDays: Set<DayOfWeek> = emptySet(),
    val longRunDay: DayOfWeek = DayOfWeek.SUNDAY,
    val targetTimeSeconds: Int? = null,
    /** The paces the athlete chose. Without them, sessions use heart-rate zones instead of paces. */
    val paces: Paces? = null,
    /** The athlete's usual pace per heart-rate zone (seconds per km), for distance estimates only. */
    val zonePaces: Map<Int, Int> = emptyMap(),
    val maxHr: Int? = null,
    /** General fitness: what it is for. */
    val focus: PlanFocus? = null,
    val wishes: PlanWishesDto = PlanWishesDto(),
    /** Coming back: how long the break was, and the weekly running time before it. */
    val away: TimeAway? = null,
    val usualWeeklySeconds: Int? = null,
    /**
     * Builds the plan anew from this week on, 0 being the first: the weeks and phases of the whole plan, with
     * [currentWeeklySeconds] and [longestRecentRunSeconds] as they are now.
     */
    val fromWeek: Int = 0,
    /** No harder runs in weeks that start before this day; worked out from the wishes when left out. */
    val quietUntil: LocalDate? = null,
)

/** Paces in seconds per km, as the athlete chose them: easy and long running, tempo, and intervals. */
data class Paces(val easy: Int, val tempo: Int, val interval: Int) {
    /**
     * Estimated pace in heart-rate zones 1 to 5, only for turning planned time into distance: zone 2 is the easy
     * pace, zone 1 a little slower, zone 3 between easy and tempo, zone 4 tempo and zone 5 intervals.
     */
    fun zonePaces(): Map<Int, Int> = mapOf(1 to easy + ZONE_1_SLOWER, 2 to easy, 3 to (easy + tempo) / 2, 4 to tempo, 5 to interval)

    companion object {
        const val ZONE_1_SLOWER = 30

        /** What can be chosen: 2:30 to 15:00 a km. */
        val RANGE = 150..900

        /** Older apps send a recent result instead: its paces. */
        fun of(fitness: RunningFitness): Paces = Paces(fitness.zonePaces().getValue(2), fitness.thresholdSecondsPerKm, fitness.intervalSecondsPerKm)
    }
}

enum class WeekPhase { BASE, BUILD, PEAK, TAPER, RECOVERY, RACE }

enum class DayKind { WORKOUT, REST, RACE }

/** What a session is for. The calendar and the coach use it; the workout itself says what to do. */
enum class SessionRole { EASY, LONG, THRESHOLD, INTERVALS, RACE }

data class PlannedDay(
    val date: LocalDate,
    val kind: DayKind,
    val role: SessionRole? = null,
    val workout: WorkoutDefinition? = null,
    val estimate: WorkoutEstimate? = null,
)

data class PlannedWeek(val index: Int, val startsOn: LocalDate, val phase: WeekPhase, val days: List<PlannedDay>) {
    /** Planned running time, the race excluded. */
    val trainingSeconds: Int get() = days.filter { it.kind == DayKind.WORKOUT }.sumOf { it.estimate?.durationSeconds ?: 0 }

    /** Planned distance, the race excluded; null when any workout's distance cannot be estimated. */
    val trainingMeters: Int?
        get() = days.filter { it.kind == DayKind.WORKOUT }.map { it.estimate?.distanceMeters }.let { d -> if (null in d) null else d.sumOf { it ?: 0 } }

    /** Planned Edwards load, the race excluded; null when any workout's load cannot be estimated. */
    val trainingLoad: Int?
        get() = days.filter { it.kind == DayKind.WORKOUT }.map { it.estimate?.load }.let { l -> if (null in l) null else l.sumOf { it ?: 0 } }

    val workouts: List<PlannedDay> get() = days.filter { it.kind != DayKind.REST }
}

data class PlanWarning(val code: String, val message: String)

data class GeneratedPlan(
    val goal: PlanGoal,
    val startDate: LocalDate,
    val endDate: LocalDate,
    /** The weekly running time the plan starts from: the current volume, or a floor for runners doing less. */
    val startWeeklySeconds: Int,
    /** Race pace in seconds per km, from the target time; null without one. */
    val goalPaceSecondsPerKm: Int?,
    val weeks: List<PlannedWeek>,
    val warnings: List<PlanWarning>,
) {
    val days: List<PlannedDay> get() = weeks.flatMap { it.days }

    companion object {
        const val GENERATOR = "fitplatform-periodization"
        const val VERSION = "3"
    }
}
