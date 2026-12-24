package io.fitplatform.backend.progress

import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.training.engine.RunningFitness
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** An activity on its own local day. */
class DatedActivity(val date: LocalDate, val activity: TimedActivity)

/** A race on the calendar that a run completed. */
class RaceDone(val on: LocalDate, val activity: TimedActivity)

/** A result entered for a plan: the day the plan was made, not the day it was run. */
class EnteredResult(val enteredOn: LocalDate, val meters: Int, val seconds: Int)

/** A best effort in a run. */
class EffortInput(val type: EffortType, val seconds: Double, val activityId: String, val on: LocalDate)

/** What a runner's fitness is read from. */
object Efforts {
    /** For how long one says something about fitness. */
    const val DAYS = 84

    /** The best fitness the 12 weeks up to [on] show: from efforts in runs, races, and results entered for a plan. */
    fun fitness(on: LocalDate, efforts: List<EffortInput>, races: List<RaceDone>, entered: List<EnteredResult>): RunningFitness? {
        val since = on.minus(DAYS, DateTimeUnit.DAY)
        fun counts(day: LocalDate) = day > since && day <= on
        val runs = efforts.filter { counts(it.on) }.map { it.type.distanceM to it.seconds }
        val raced = races.filter { counts(it.on) }.mapNotNull { r -> r.activity.summary.let { a -> a.distanceM?.let { m -> a.elapsedS?.let { s -> m to s } } } }
        val told = entered.filter { counts(it.enteredOn) }.map { it.meters.toDouble() to it.seconds.toDouble() }
        return (runs + raced + told).mapNotNull { (meters, seconds) -> RunningFitness.fromPerformance(meters, seconds) }.maxByOrNull { it.vo2max }
    }

    /** Races on the calendar that a run completed. */
    fun racesDone(workouts: List<ScheduledWorkoutDto>): List<ScheduledWorkoutDto> =
        workouts.filter { it.kind == ScheduledWorkoutKind.RACE && it.status == ScheduledWorkoutStatus.COMPLETED && it.completedActivityId != null }

    fun time(a: TimedActivity): Double? = a.timerS ?: a.summary.elapsedS
}
