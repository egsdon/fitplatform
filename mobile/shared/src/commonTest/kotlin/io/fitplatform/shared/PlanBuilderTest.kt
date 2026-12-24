package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanWeakSpot
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.RunningHabitsDto
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.domain.Outcome
import io.fitplatform.shared.calendar.PlanDraftViewModel
import io.fitplatform.shared.calendar.PlanStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The questions before a plan: which are asked, what is filled in already, and what is sent. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanBuilderTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun builder(training: FakeTraining = FakeTraining(), restDays: Set<Int> = emptySet()) = PlanDraftViewModel(training, FakeProfiles(restDays = restDays))

    @Test
    fun aPurposeSetsTheUsualWeeksUntilYouPickThem() = runTest {
        val vm = builder()
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.VO2MAX)
        assertEquals("8", vm.state.value.weeks)
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.COMEBACK)
        assertEquals("10", vm.state.value.weeks)
        vm.setAway(TimeAway.LONGER)
        assertEquals("12", vm.state.value.weeks, "a longer break takes longer")
        vm.setWeeks(9)
        vm.setAway(TimeAway.WEEKS)
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.SPEED)
        assertEquals("9", vm.state.value.weeks, "yours now")
        vm.pickGoal(TrainingGoal.TEN_K)
        assertNull(vm.state.value.focus)
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS)
        assertEquals(PlanFocus.FITNESS, vm.state.value.focus, "without a purpose of its own it is for all of it")
    }

    @Test
    fun gettingFitterStillAsksHow() = runTest {
        val vm = builder()
        vm.startWith(TrainingGoal.GENERAL_FITNESS)
        assertEquals(PlanStep.GOAL to PlanFocus.FITNESS, vm.state.value.step to vm.state.value.focus)
    }

    @Test
    fun onlyQuestionsThatChangeThePlanAreAsked() = runTest {
        val vm = builder()
        assertEquals(PlanStep.entries, vm.state.value.steps)
        assertTrue(vm.state.value.asksWeakSpot && vm.state.value.asksHills)
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.SPEED)
        assertFalse(vm.state.value.asksWeakSpot, "the purpose says it")
        assertTrue(vm.state.value.asksEffort)
        vm.update { it.copy(hurts = true) }
        assertFalse(PlanStep.EFFORT in vm.state.value.steps, "careful whatever is asked")
        assertFalse(vm.state.value.asksHills)
        vm.update { it.copy(hurts = false) }
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.MAINTAIN)
        assertFalse(PlanStep.EFFORT in vm.state.value.steps, "it stays the same")
        vm.pickGoal(TrainingGoal.TEN_K)
        vm.update { it.copy(hurts = true) }
        assertTrue(PlanStep.EFFORT in vm.state.value.steps, "what is harder still counts")
    }

    @Test
    fun whatIsKnownFromYourRunsIsFilledInUntilYouSayOtherwise() = runTest {
        val training = FakeTraining()
        training.zones = Outcome.Success(RunningZonesDto(habits = RunningHabitsDto(weeklySeconds = 9_000, longestRunSeconds = 4_500, runsPerWeek = 3, runDays = listOf(2, 4, 6), longRunDay = 6)))
        val vm = builder(training)
        val s = vm.state.value
        assertEquals(listOf(3, 6), listOf(s.runDaysPerWeek, s.longRunDay))
        assertEquals(setOf(1, 3, 5, 7), s.shownRestDays)
        assertEquals(150 to 75, s.weeklyShown to s.longestShown)
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.ENDURANCE)
        vm.submit()
        val sent = training.drafts.last()
        assertEquals(setOf(1, 3, 5, 7), sent.restDays, "the server doesn't know what was shown")
        assertNull(sent.currentWeeklySeconds, "measured there")

        vm.setRuns(4)
        assertEquals(emptySet(), vm.state.value.shownRestDays, "more runs than usual: other days are needed")
        vm.setLongRunDay(7)
        vm.update { it.copy(weeklyMinutes = "200") }
        assertEquals(200, vm.state.value.weeklyShown)

        // Rest days in the profile were chosen: they stand.
        val chosen = builder(training, restDays = setOf(5, 6)).state.value
        assertEquals(setOf(5, 6), chosen.shownRestDays)
        assertEquals(7, chosen.longRunDay, "not on a rest day")

        // Someone who runs twice a week starts at the least a plan has.
        training.zones = Outcome.Success(RunningZonesDto(habits = RunningHabitsDto(3_000, 1_800, 2, listOf(2, 4))))
        assertEquals(3 to emptySet(), builder(training).state.value.let { it.runDaysPerWeek to it.shownRestDays })
    }

    @Test
    fun comingBackNeedsTheBreakAndTheWeekBeforeIt() = runTest {
        val training = FakeTraining()
        val vm = builder(training)
        vm.startWith(TrainingGoal.GENERAL_FITNESS, PlanFocus.COMEBACK)
        assertEquals(PlanStep.NOW, vm.state.value.step)
        vm.next()
        assertEquals(PlanStep.NOW to setOf("away", "usualWeeklySeconds"), vm.state.value.step to vm.state.value.errors.keys)
        vm.setAway(TimeAway.MONTHS)
        vm.update { it.copy(usualMinutes = "240") }
        vm.next()
        assertEquals(PlanStep.WHEN, vm.state.value.step)
        vm.submit()
        val sent = training.drafts.single()
        assertEquals(PlanFocus.COMEBACK, sent.focus)
        assertEquals(TimeAway.MONTHS to 14_400, sent.away to sent.usualWeeklySeconds)
        assertEquals(10, sent.weeks)
    }

    @Test
    fun wishesAreSentAsAnsweredAndLeftOutWhereTheyWereNotAsked() = runTest {
        val training = FakeTraining()
        val vm = builder(training)
        vm.update { it.copy(raceDate = LocalDate(2027, 3, 14), effort = PlanEffort.HARDER, weakSpot = PlanWeakSpot.SPEED, hills = false, maxRunMinutes = 60) }
        vm.submit()
        assertEquals(PlanWishesDto(PlanEffort.HARDER, PlanWeakSpot.SPEED, hills = false, maxRunSeconds = 3600), training.drafts.last().wishes)
        assertNull(training.drafts.last().focus)

        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.MAINTAIN)
        vm.submit()
        assertEquals(PlanWishesDto(maxRunSeconds = 3600), training.drafts.last().wishes, "neither effort, weak spot nor hills were asked")
        assertNull(training.drafts.last().away)
    }

    @Test
    fun anAnswerChangedFromTheSummaryLeadsBackToIt() = runTest {
        val vm = builder()
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.VO2MAX)
        while (vm.state.value.step != PlanStep.SUMMARY) vm.next()
        vm.goTo(PlanStep.WEEK)
        vm.setRuns(5)
        vm.next()
        assertEquals(PlanStep.SUMMARY, vm.state.value.step)
        vm.goTo(PlanStep.EFFORT)
        assertTrue(vm.back())
        assertEquals(PlanStep.SUMMARY, vm.state.value.step)
        assertTrue(vm.back(), "from the summary itself back is the question before it")
        assertEquals(PlanStep.PACES, vm.state.value.step)
        vm.next()

        // A race instead: its day is still missing, so that is asked before the summary.
        vm.goTo(PlanStep.GOAL)
        vm.pickGoal(TrainingGoal.HALF_MARATHON)
        vm.next()
        assertEquals(PlanStep.WHEN, vm.state.value.step)
        vm.update { it.copy(raceDate = LocalDate(2027, 4, 18)) }
        vm.next()
        assertEquals(PlanStep.SUMMARY, vm.state.value.step)
    }

    @Test
    fun daysThatDontWorkAreSaidBeforeAskingTheServer() = runTest {
        val training = FakeTraining()
        val vm = builder(training, restDays = setOf(1, 2, 3, 4))
        vm.pickGoal(TrainingGoal.GENERAL_FITNESS, PlanFocus.SPEED)
        vm.goTo(PlanStep.WEEK)
        vm.next()
        assertEquals(PlanStep.WEEK to setOf("restDays"), vm.state.value.step to vm.state.value.errors.keys)
        vm.setRuns(3)
        vm.setLongRunDay(2)
        vm.next()
        assertEquals(setOf("longRunDay"), vm.state.value.errors.keys)
        assertTrue(training.drafts.isEmpty())
    }
}
