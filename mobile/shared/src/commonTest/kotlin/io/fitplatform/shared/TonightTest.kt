package io.fitplatform.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.streets.LooseStreetDto
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.shared.home.HomeState
import io.fitplatform.shared.town.Signs
import io.fitplatform.shared.town.Tonight
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TonightTest {
    private val monday = LocalDate(2026, 12, 7)
    private fun home(vararg w: PlannedWorkout, plan: Boolean = true, today: LocalDate = monday, ran: Boolean = false) = HomeState(
        today, week = week(monday, *w, activities = if (ran) listOf(aRun("r", "2026-12-07T07:00:00Z")) else emptyList()), currentPlan = planSummary.takeIf { plan }, loaded = true,
    )
    private val easy = workout("a", monday)

    @Test
    fun todays_easy_run_is_a_loop_as_long_as_it() = assertEquals(Tonight.Loop(5400, easy), Tonight.of(home(easy), usualM = 9000))

    @Test
    fun a_workout_with_steps_is_run_as_it_is() {
        fun with(vararg steps: WorkoutStep) = easy.copy(definition = easy.definition.copy(steps = steps.toList()))
        val run = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600))
        for (w in listOf(with(WorkoutStep.Repeat(4, listOf(run))), with(run.copy(intent = StepIntent.WARMUP), run))) assertEquals(Tonight.Go(w), Tonight.of(home(w), 9000))
    }

    @Test
    fun what_isnt_a_run_or_has_no_length_gets_no_loop() {
        val ride = easy.copy(definition = easy.definition.copy(sport = Sport.CYCLING))
        val unknown = easy.copy(estimate = easy.estimate.copy(distanceMeters = null))
        val short = easy.copy(estimate = easy.estimate.copy(distanceMeters = 1500))
        for (w in listOf(ride, unknown, short)) assertEquals(Tonight.Go(w), Tonight.of(home(w), 9000))
    }

    @Test
    fun a_day_the_plan_leaves_free_stays_free() {
        assertEquals(Tonight.Quiet, Tonight.of(home(), 9000))
        val ahead = home().copy(currentPlan = planSummary.copy(startDate = LocalDate(2026, 12, 21)))
        assertEquals(Tonight.Quiet, Tonight.of(ahead, 9000), "also before it starts")
    }

    @Test
    fun without_a_plan_it_is_as_long_as_usual() {
        assertEquals(Tonight.Loop(9000, null), Tonight.of(home(plan = false), 9000))
        assertEquals(Tonight.Go(null), Tonight.of(home(plan = false), 1200))
        assertEquals(Tonight.First, Tonight.of(home(plan = false), null))
    }

    @Test
    fun after_the_run_it_is_done() {
        assertEquals(Tonight.Ran, Tonight.of(home(workout("a", monday, ScheduledWorkoutStatus.COMPLETED)), 9000))
        assertEquals(Tonight.Ran, Tonight.of(home(ran = true), 9000))
        assertEquals(Tonight.Loop(5400, easy), Tonight.of(home(easy, ran = true), 9000), "another run doesn't do the workout")
    }

    @Test
    fun nothing_is_said_before_the_calendar_was_read() {
        assertEquals(Tonight.Unknown, Tonight.of(home().copy(loaded = false), 9000))
        assertEquals(Tonight.Unread, Tonight.of(home().copy(week = null), 9000))
    }

    @Test
    fun the_usual_run_is_the_middle_one_of_the_last_ten() {
        fun runs(vararg km: Int?) = km.mapIndexed { i, k -> aRun("$i", "2026-12-07T07:00:00Z").copy(distanceM = k?.let { it * 1000.0 }) }
        assertEquals(6000, Tonight.usual(runs(5, 6, 21)))
        assertEquals(6000, Tonight.usual(runs(5, null, 6, 0, 21)))
        assertEquals(5000, Tonight.usual(runs(5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30)))
        assertNull(Tonight.usual(emptyList()))
    }

    private fun loose(vararg names: String) = names.mapIndexed { i, n -> LooseStreetDto(n, i, null, 45.0, 20.0) }

    @Test
    fun the_soonest_sign_always_hangs_and_then_those_the_loop_saves() {
        val five = loose("A", "B", "C", "D", "E")
        fun names(saves: List<String>) = Signs.pick(five, saves).map { it.name }
        assertEquals(listOf("A", "B", "C"), names(emptyList()))
        assertEquals(listOf("A", "D", "E"), names(listOf("E", "D")))
        assertEquals(listOf("A", "C", "D"), names(listOf("C", "D", "E")))
        assertEquals(listOf("A", "D", "B"), names(listOf("D", "somewhere else")), "the last ones go first when they are too far apart to show")
        assertEquals(listOf("A"), Signs.pick(loose("A"), listOf("A")).map { it.name })
    }

    @Test
    fun of_those_that_go_on_the_same_day_the_loops_own_come_first() {
        val day = loose("A", "B", "C", "D", "E").map { it.copy(daysLeft = 1) }
        assertEquals(listOf("D", "E", "A"), Signs.pick(day, listOf("D", "E")).map { it.name })
        // One that a rival can take with a run is more urgent than one that has days left.
        val rival = listOf(LooseStreetDto("R", 9, "Ana", 45.0, 20.0)) + day.map { it.copy(daysLeft = 9) }
        assertEquals(listOf("R", "D", "A"), Signs.pick(rival, listOf("D")).map { it.name })
    }

    @Test
    fun no_sign_covers_another_and_none_leaves_the_picture() {
        val size = IntSize(100, 40)
        val room = IntSize(400, 300)
        fun at(spots: List<Offset?>) = Signs.place(spots.map { size }, spots, room, stem = 10)
        assertEquals(listOf<IntOffset?>(IntOffset(150, 150)), at(listOf(Offset(200f, 200f))))
        assertEquals(listOf<IntOffset?>(IntOffset(0, 150), IntOffset(300, 150)), at(listOf(Offset(5f, 200f), Offset(399f, 200f))))
        val (first, second) = at(listOf(Offset(200f, 200f), Offset(210f, 205f)))
        assertEquals(IntOffset(150, 150), first, "the first stays")
        assertEquals(IntOffset(160, 106), second, "and the next moves over it")
        assertEquals(listOf(true, false, true), at(listOf(Offset(200f, 55f), Offset(200f, 60f), Offset(320f, 60f))).map { it != null }, "where there is no room there is none")
        assertEquals(listOf<IntOffset?>(null), at(listOf(null)))
        assertEquals(listOf<IntOffset?>(null), at(listOf(Offset(200f, 900f))), "its street is outside")
    }
}
