package io.fitplatform.shared

import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.AdviceNightDto
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.domain.AdviceChange
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlanAdvice
import io.fitplatform.domain.PlanNews
import io.fitplatform.shared.calendar.AdviceViewModel
import io.fitplatform.shared.calendar.adviceWords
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AdviceTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** A Wednesday. */
    private val today = LocalDate(2026, 12, 9)
    private fun day(d: Int) = LocalDate(2026, 12, d)

    private fun words(a: PlanAdvice) = adviceWords(a, today, UnitSystem.METRIC).let { w ->
        listOfNotNull(w.title.english(), w.line?.english()) + w.rows.map { (l, v) -> "${l.english()}: ${v.english()}" } + w.yes.english()
    }

    @Test
    fun aRoughNightSaysWhatWasMeasuredAndWhatEachDayBecomes() {
        val hard = workout("hard", today)
        val easy = workout("easy", day(11))
        val swap = listOf(AdviceChange(hard, hard.copy(scheduledOn = day(11))), AdviceChange(easy, easy.copy(scheduledOn = today)))
        val hrv = words(PlanAdvice("a", AdviceKind.EASE_TODAY, swap, AdviceNightDto(20_000, 70, 38, 45, lowHrv = true)))
        assertEquals("Rough night. Take it easier today?", hrv[0])
        assertEquals("Your HRV was 38, usually it's 45 or more.", hrv[1])
        assertTrue(hrv[2].startsWith("Today: ") && hrv[3].startsWith("Friday: "), "$hrv")
        assertEquals("Change it", hrv.last())
        val sleep = words(PlanAdvice("a", AdviceKind.EASE_TODAY, swap, AdviceNightDto(17_400, lowHrv = false)))
        assertEquals("You slept 4 h 50 min.", sleep[1])
    }

    @Test
    fun aMissedRunNamesItsDayAndWhatItReplaces() {
        val missed = workout("m", day(7))
        val gone = workout("e", day(10))
        val a = words(PlanAdvice("a", AdviceKind.MISSED_RUN, listOf(AdviceChange(missed, missed.copy(scheduledOn = day(10))), AdviceChange(gone, null))))
        assertEquals("Missed Monday's run. Move it?", a[0])
        assertTrue(a[1].startsWith("Instead of "), "$a")
        assertTrue(a[2].startsWith("Tomorrow: "), "$a")
        assertEquals(4, a.size, "the run left out has no row: $a")
        val drop = words(PlanAdvice("a", AdviceKind.DROP_MISSED, listOf(AdviceChange(workout("m", day(8)), null))))
        assertEquals(listOf("Missed yesterday's run. Let it go?", "No good day left for it.", "Let it go"), drop)
    }

    @Test
    fun newPacesShowBesideTheOldOnes() {
        val a = words(PlanAdvice("a", AdviceKind.FASTER_PACES, pacesNow = PlanPacesDto(330, 275, 255), pacesNew = PlanPacesDto(330, 270, 250)))
        assertEquals(listOf("You're faster than your plan. Speed it up?", "Tempo: 4:30, now 4:35", "Intervals: 4:10, now 4:15", "Change it"), a)
    }

    @Test
    fun aPlanBuiltAnewSaysWhyAndFromWhen() {
        val fit = words(PlanAdvice("a", AdviceKind.FIT_TO_RUNS, plannedSeconds = 26_400, ranSeconds = 14_400, from = day(14)))
        assertEquals(listOf("You run less than the plan. Fit it to you?", "You ran 4 h of 7 h 20 min in two weeks.", "From Monday 14 December: the weeks are built anew", "Change it"), fit)
        assertEquals("Your hard runs feel too hard. Make them easier?", words(PlanAdvice("a", AdviceKind.EASIER_PLAN, from = day(14)))[0])
        assertEquals("Your hard runs feel easy. Step it up?", words(PlanAdvice("a", AdviceKind.HARDER_PLAN, from = day(14)))[0])
    }

    @Test
    fun anAnswerChangesThePlanOnceAndAnOldOneSaysSo() = runTest {
        val training = FakeTraining()
        training.news = Outcome.Success(PlanNews(PlanAdvice("a", AdviceKind.DROP_MISSED)))
        val vm = AdviceViewModel(training)
        vm.answer(true)
        assertEquals(emptyList(), training.calls, "nothing suggested yet, nothing to answer")
        vm.refresh()
        assertEquals("a", vm.state.value.news.advice?.id)

        training.news = Outcome.Success(PlanNews())
        vm.answer(true)
        assertTrue("answer a true" in training.calls)
        assertNull(vm.state.value.news.advice)
        assertEquals(1, vm.state.value.changed)
        assertEquals("Plan changed.", vm.state.value.message?.english())

        training.news = Outcome.Success(PlanNews(PlanAdvice("b", AdviceKind.DROP_MISSED)))
        vm.refresh()
        training.news = Outcome.Failure(AppError.Network)
        vm.answer(false)
        assertTrue(vm.state.value.messageIsError)
        assertEquals("b", vm.state.value.news.advice?.id, "still there to answer")
    }

    @Test
    fun aBreakStartsAndEnds() = runTest {
        val training = FakeTraining()
        val vm = AdviceViewModel(training)
        training.news = Outcome.Success(PlanNews(currentBreak = PlanBreakDto("b", BreakReason.SICK, today, day(11), day(13))))
        vm.startBreak(BreakReason.SICK, today, day(11))
        assertTrue("break SICK 2026-12-09 2026-12-11" in training.calls)
        assertNotNull(vm.state.value.news.currentBreak)
        training.news = Outcome.Success(PlanNews())
        vm.endBreak(today)
        assertTrue("endBreak b" in training.calls)
        assertEquals("Welcome back.", vm.state.value.message?.english())
    }
}
