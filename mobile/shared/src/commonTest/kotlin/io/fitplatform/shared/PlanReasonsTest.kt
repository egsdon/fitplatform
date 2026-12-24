package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.domain.Plan
import io.fitplatform.domain.PlanWeek
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.Volume
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.shared.calendar.PlanAim
import io.fitplatform.shared.calendar.changeForm
import io.fitplatform.shared.calendar.changeOf
import io.fitplatform.shared.calendar.goalHeight
import io.fitplatform.shared.calendar.planFacts
import io.fitplatform.shared.calendar.planWhy
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a plan's page says about how it was built: only what its own weeks hold. */
class PlanReasonsTest {
    private val first = LocalDate(2026, 12, 7)
    private val inputs = PlanInputsDto(
        runDaysPerWeek = 4, restDays = listOf(1, 5), restDaysSource = InputSource.ENTERED, longRunDay = 7, currentWeeklySeconds = 9_000,
        currentWeeklySource = InputSource.ACTIVITIES, longestRecentRunSeconds = 3_600, longestRecentRunSource = InputSource.ACTIVITIES,
    )

    private fun run(role: WorkoutRole?, minutes: Int, name: String = "Easy run"): PlannedWorkout = workout("w", first).let {
        it.copy(role = role, estimate = WorkoutEstimate(minutes * 60, null, null, emptySet()), definition = it.definition.copy(name = name))
    }

    private fun plan(weeks: List<List<PlannedWorkout>>, inputs: PlanInputsDto = this.inputs, goal: TrainingGoal = TrainingGoal.GENERAL_FITNESS, focus: PlanFocus? = PlanFocus.VO2MAX, easier: Set<Int> = emptySet()) = Plan(
        planSummary.copy(goal = goal, focus = focus, raceDate = null), inputs, emptyList(),
        weeks.mapIndexed { i, all ->
            val on = first.plus(DatePeriod(days = 7 * i))
            PlanWeek(i + 1, on, if (i in easier) TrainingPhase.RECOVERY else TrainingPhase.BUILD, Volume(0, 0, true), Volume(0, 0, true), all.map { it.copy(scheduledOn = on) })
        },
    )

    private fun facts(p: Plan) = planFacts(p).map { (l, v) -> "${uiText(l).english()}: ${v.english()}" }

    @Test
    fun factsAreReadOffTheWeeks() {
        val easy = run(WorkoutRole.EASY, 40)
        val p = plan(
            listOf(
                listOf(easy, run(WorkoutRole.INTERVALS, 40, "Intervals 5 × 2 min"), run(WorkoutRole.LONG, 65), run(null, 30, "Strength: squats")),
                listOf(easy, run(WorkoutRole.INTERVALS, 50, "Intervals 5 × 3 min"), run(WorkoutRole.THRESHOLD, 50, "Tempo 20 min"), run(WorkoutRole.LONG, 80)),
                listOf(easy, run(WorkoutRole.INTERVALS, 40, "Hills 8 × 45 s"), run(WorkoutRole.LONG, 60)),
            ),
            easier = setOf(2),
        )
        assertEquals(
            listOf(
                "Running a week: 2 h 30 min now, up to 3 h 40 min in week 2", "Long run: 1 h now, up to 1 h 20 min",
                "Hard runs: 2 × intervals, 1 × tempo, 1 × hills", "Easy runs: 6 of 10", "Easier weeks: 1",
            ),
            facts(p),
        )
        assertEquals("Hard repeats of 2 to 4 minutes raise VO2max most.", planWhy(p).english())
    }

    @Test
    fun aPlanThatDoesNotGrowDoesNotSaySo() {
        val same = listOf(run(WorkoutRole.EASY, 45), run(WorkoutRole.INTERVALS, 45, "Fast repeats 8 × 30 s"), run(WorkoutRole.LONG, 60))
        val p = plan(listOf(same, same), focus = PlanFocus.MAINTAIN)
        assertEquals(listOf("Running a week: up to 2 h 30 min", "Long run: up to 1 h", "Hard runs: 2 × fast repeats", "Easy runs: 4 of 6"), facts(p))
    }

    @Test
    fun aCarefulStartNamesItsFirstHardRunAndARaceIsNotCountedAsTraining() {
        val easy = listOf(run(WorkoutRole.EASY, 30), run(WorkoutRole.LONG, 40))
        val back = plan(listOf(easy, easy, easy + run(WorkoutRole.THRESHOLD, 30, "Threshold 2 × 6 min")), inputs.copy(currentWeeklySeconds = 0, longestRecentRunSeconds = 0), focus = PlanFocus.COMEBACK)
        assertTrue("First hard run: Monday 21 December" in facts(back), "${facts(back)}")
        assertTrue("Running a week: up to 1 h 40 min" in facts(back), "nothing run now")
        val race = plan(listOf(easy, listOf(run(WorkoutRole.EASY, 30), run(WorkoutRole.INTERVALS, 40, "4 × 5 min at race pace"), run(WorkoutRole.RACE, 240, "Marathon"))), goal = TrainingGoal.MARATHON, focus = null)
        assertEquals("Hard runs: 1 × race pace", facts(race).first { it.startsWith("Hard") })
        assertFalse(facts(race).any { "5 h" in it }, "the race itself is no training week: ${facts(race)}")
        assertEquals("Mostly easy, and the hard runs get closer to your race.", planWhy(race).english())
    }

    @Test
    fun onlyWhatChangedIsAskedFor() {
        val p = plan(emptyList(), inputs.copy(wishes = PlanWishesDto(effort = PlanEffort.HARDER, hills = false)))
        val form = changeForm(p)
        assertNull(form.changeOf(p), "nothing changed")
        assertEquals(ReshapePlanRequest(runDaysPerWeek = 3), form.copy(runDaysPerWeek = 3).changeOf(p))
        assertEquals(ReshapePlanRequest(restDays = listOf(1), longRunDay = 5), form.copy(restDays = setOf(1), longRunDay = 5).changeOf(p))
        assertNull(form.copy(runDaysPerWeek = 6).changeOf(p), "six runs don't fit beside two rest days")
        assertNull(form.copy(longRunDay = 1).changeOf(p), "a rest day")
        // Something hurts: careful from here on, also once it's gone.
        assertEquals(ReshapePlanRequest(wishes = PlanWishesDto(hurts = true)), form.copy(hurts = true).changeOf(p))
    }

    @Test
    fun everyAimHasAHillOfItsOwnWithinTheSky() {
        val aims = TrainingGoal.entries.filter { it != TrainingGoal.GENERAL_FITNESS }.map { PlanAim(it) } + PlanFocus.entries.map { PlanAim(TrainingGoal.GENERAL_FITNESS, it) }
        val hills = aims.map { a -> (0..20).map { goalHeight(a, it / 20f) } }
        assertEquals(aims.size, hills.distinct().size)
        hills.forEachIndexed { i, h -> assertTrue(h.all { it in -0.2f..1.05f }, "${aims[i]} $h") }
        assertTrue(goalHeight(PlanAim(TrainingGoal.GENERAL_FITNESS, PlanFocus.COMEBACK), 0f) > goalHeight(PlanAim(TrainingGoal.GENERAL_FITNESS, PlanFocus.COMEBACK), 0.3f), "down before up")
    }
}
