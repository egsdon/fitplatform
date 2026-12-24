package io.fitplatform.shared

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.ComplianceSummaryDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.designsystem.HouseTime
import io.fitplatform.domain.ActivitySummary
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.CalendarWeek
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Volume
import io.fitplatform.shared.calendar.CalendarUiState
import io.fitplatform.shared.calendar.Plot
import io.fitplatform.shared.calendar.upTheRoad
import io.fitplatform.shared.calendar.weekLine
import io.fitplatform.shared.calendar.weekStreet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** The week as a street of seven houses. */
class WeekStreetTest {
    private val monday = LocalDate(2026, 12, 7)
    private val thursday = LocalDate(2026, 12, 10)
    private fun on(i: Int) = monday.plus(DatePeriod(days = i))

    private fun planned(i: Int, meters: Int? = 6000, seconds: Int? = 1800, status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED) =
        workout("w$i", on(i), status).copy(estimate = WorkoutEstimate(seconds, meters, 40, emptySet()))

    private fun week(workouts: List<PlannedWorkout> = emptyList(), done: Map<Int, List<ActivitySummary>> = emptyMap(), rest: Set<Int> = emptySet(), from: LocalDate = monday, planned: Volume = Volume(0, 0, true), actual: Volume = Volume(0, 0, true)) =
        CalendarWeek(from, "plan", null, planned, actual, (0 until 7).map { i -> CalendarDay(from.plus(DatePeriod(days = i)), workouts.filter { it.scheduledOn == from.plus(DatePeriod(days = i)) }, done[i].orEmpty(), i in rest) })

    private fun run(km: Double) = aRun("r$km", "2026-12-07T06:00:00Z").copy(distanceM = km * 1000)

    @Test
    fun a_house_for_each_run_a_tree_for_rest_and_what_was_missed_stays_dark() {
        val street = weekStreet(monday, week(listOf(planned(0), planned(1), planned(3), planned(5, 14_000)), mapOf(0 to listOf(run(6.2))), rest = setOf(2, 4, 6)), thursday, planSummary)
        assertEquals(listOf(Plot.Run(6000.0, 6200.0), Plot.Run(6000.0, 0.0), Plot.Rest, Plot.Run(6000.0, 0.0), Plot.Rest, Plot.Run(14_000.0, 0.0), Plot.Rest), street.map { it.plot })
        assertEquals(listOf(HouseTime.PAST, HouseTime.PAST, HouseTime.PAST, HouseTime.TODAY, HouseTime.COMING, HouseTime.COMING, HouseTime.COMING), street.map { it.time })
    }

    @Test
    fun without_a_distance_it_has_a_clock_and_other_sports_a_low_house() {
        val gym = planned(1).let { it.copy(definition = it.definition.copy(sport = Sport.STRENGTH)) }
        val ride = aRun("b", "2026-12-07T06:00:00Z", Sport.CYCLING)
        val treadmill = run(0.0).copy(distanceM = null, movingS = 1500.0)
        val street = weekStreet(monday, week(listOf(planned(0, meters = null), gym), mapOf(1 to listOf(run(5.0)), 2 to listOf(ride), 3 to listOf(treadmill))), thursday, planSummary)
        assertEquals(Plot.Timed(1800, false), street[0].plot)
        assertEquals(Plot.Run(null, 5000.0), street[1].plot, "the run is the house")
        assertEquals(Plot.Other(Sport.CYCLING, true), street[2].plot)
        assertEquals(Plot.Timed(1500, true), street[3].plot)
        assertEquals(Plot.Other(Sport.STRENGTH, false), weekStreet(monday, week(listOf(gym)), monday, planSummary)[1].plot)
    }

    @Test
    fun a_workout_done_by_a_run_of_another_day_is_lit() {
        val moved = planned(1, status = ScheduledWorkoutStatus.COMPLETED).copy(compliance = ComplianceSummaryDto(StepAlignment.LAPS, 1, 1, null, 1850.0, 6100.0))
        assertEquals(Plot.Run(6000.0, 6100.0), weekStreet(monday, week(listOf(moved)), thursday, planSummary)[1].plot)
    }

    @Test
    fun without_a_plan_only_what_was_done_stands_there() {
        val street = weekStreet(monday, week(done = mapOf(1 to listOf(run(5.0)))), thursday, null)
        assertEquals(Plot.Run(null, 5000.0), street[1].plot)
        assertEquals(6, street.count { it.plot == Plot.Nothing })
        // Before a plan starts nothing is asked of a day.
        val later = planSummary.copy(startDate = on(3))
        assertEquals(listOf(Plot.Nothing, Plot.Nothing, Plot.Nothing, Plot.Rest), weekStreet(monday, week(rest = setOf(3)), thursday, later).map { it.plot }.take(4))
        assertEquals(7, weekStreet(monday, null, thursday, planSummary).count { it.plot == Plot.Nothing }, "not saved: nothing made up")
    }

    @Test
    fun the_title_says_how_much_of_the_week_is_run() {
        fun said(planned: Volume, actual: Volume, today: LocalDate = thursday) = weekLine(week(planned = planned, actual = actual), today, UnitSystem.METRIC)?.english()
        assertEquals("14 of 34 km this week", said(Volume(9000, 34_000, true), Volume(4000, 14_000, true)))
        assertEquals("0 of 34 km this week", said(Volume(9000, 34_000, true), Volume(0, 0, true)))
        assertEquals("14 km this week", said(Volume(0, 0, true), Volume(4000, 14_000, true)))
        assertEquals("34 km planned", said(Volume(9000, 34_000, true), Volume(0, 0, true), LocalDate(2026, 12, 1)))
        assertEquals("14 of 34 km", said(Volume(9000, 34_000, true), Volume(4000, 14_000, true), on(7)), "a week gone by")
        assertEquals("14 km", said(Volume(0, 0, true), Volume(4000, 14_000, true), on(7)))
        assertNull(said(Volume(0, 0, true), Volume(0, 0, true)))
    }

    @Test
    fun up_the_road_are_the_next_four_weeks_and_the_race() {
        val race = planSummary.copy(raceDate = LocalDate(2027, 1, 3), endDate = LocalDate(2027, 1, 3))
        fun later(n: Int) = monday.plus(DatePeriod(days = 7 * n)).let { m -> m to week(listOf(planned(0).copy(scheduledOn = m), planned(5, 12_000, 3600).copy(scheduledOn = m.plus(DatePeriod(days = 5)))), rest = setOf(1), from = m, planned = Volume(5400, 18_000, true)) }
        val s = CalendarUiState(today = thursday, weekStart = monday, weeks = (0..5).associate(::later), currentPlan = race)
        val ahead = upTheRoad(s)
        assertEquals(listOf(7, 14, 21).map(::on), ahead.map { it.monday }, "none after the race")
        assertEquals(listOf(0.5f, 0f, 0f, 0f, 0f, 1f, 0f), ahead[0].days)
        assertEquals("18 km", ahead[0].volume?.english())
        assertEquals(listOf(null, null, 6), ahead.map { it.race })
        assertEquals(4, upTheRoad(s.copy(currentPlan = planSummary)).size)
        assertEquals(1, upTheRoad(s.copy(currentPlan = planSummary, weeks = listOf(0, 1).associate(::later))).size, "only what is known")
        assertEquals(0, upTheRoad(s.copy(currentPlan = null)).size)
    }
}
