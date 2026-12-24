package io.fitplatform.backend.training.advice

import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.StepActualDto
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test

class PlanAdvisorTest {
    private fun day(d: Int) = LocalDate(2026, 12, d)

    private val inputs = PlanInputsDto(
        runDaysPerWeek = 4, restDays = listOf(1, 5), restDaysSource = InputSource.ENTERED, longRunDay = 7,
        currentWeeklySeconds = 3 * 3600, currentWeeklySource = InputSource.ENTERED,
        longestRecentRunSeconds = 75 * 60, longestRecentRunSource = InputSource.ENTERED,
        paces = PlanPacesDto(330, 275, 255), zonePacesSecondsPerKm = mapOf(1 to 360, 2 to 330, 3 to 302, 4 to 275, 5 to 255),
    )

    private fun at(pace: Int, minutes: Int) = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60), StepTarget.Pace(pace, 5))

    private fun w(
        id: String, on: LocalDate, role: WorkoutRole = WorkoutRole.EASY, status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED,
        minutes: Int = 40, planId: String? = "p", may: String? = null,
    ) = ScheduledWorkoutDto(
        id = id, planId = planId, scheduledOn = on, kind = if (role == WorkoutRole.RACE) ScheduledWorkoutKind.RACE else ScheduledWorkoutKind.WORKOUT, role = role,
        definition = WorkoutDefinition(sport = Sport.RUNNING, name = role.name, steps = listOf(at(if (role == WorkoutRole.EASY) 330 else 275, minutes))),
        estimate = WorkoutEstimate(minutes * 60, null, null, emptySet()), status = status, suggestedActivityId = may, version = 1,
        updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
    )

    /** Two weeks from Monday 14 December: easy Tuesday, hard Wednesday, easy Saturday, long Sunday. */
    private val calendar = listOf(
        w("e1", day(15)), w("t1", day(16), WorkoutRole.THRESHOLD, minutes = 60), w("e2", day(19)), w("l1", day(20), WorkoutRole.LONG, minutes = 90),
        w("e3", day(22)), w("t2", day(23), WorkoutRole.INTERVALS, minutes = 60), w("e4", day(26)), w("l2", day(27), WorkoutRole.LONG, minutes = 90),
    )

    private fun input(
        today: LocalDate, workouts: List<ScheduledWorkoutDto> = calendar, night: Night? = null, ranToday: Boolean = false,
        phases: Map<LocalDate, TrainingPhase> = emptyMap(), sessions: List<PaceSession> = emptyList(), answered: Map<String, LocalDate> = emptyMap(),
    ) = AdviceInput(today, "p", day(31), inputs, workouts, phases, night, ranToday, sessions, answered, maxHr = 190)

    /** Everything before [today] done, but for those in [missed]. */
    private fun doneBut(today: LocalDate, vararg missed: String, workouts: List<ScheduledWorkoutDto> = calendar) =
        workouts.map { if (it.scheduledOn < today && it.id !in missed) it.copy(status = ScheduledWorkoutStatus.COMPLETED) else it }

    private val lowHrv = Night(7 * 3600, 80, 38, 45)

    private fun moves(a: Advice?) = a?.changes.orEmpty().map {
        when (it) {
            is PlanChange.Move -> "${it.workout.id} to ${it.to.day}"
            is PlanChange.Ease -> "${it.workout.id} easy ${(it.definition.steps.single() as WorkoutStep.Single).duration}"
            is PlanChange.Skip -> "${it.workout.id} skipped"
        }
    }

    @Test
    fun `a night is rough when HRV is under your own range or the sleep was very short, and unknown is never rough`() {
        assertTrue(lowHrv.rough)
        assertTrue(Night(4 * 3600 + 1800, null, null, null).rough)
        assertTrue(Night(5 * 3600 + 1800, 52, 50, 45).rough)
        assertTrue(!Night(5 * 3600 + 1800, 70, 50, 45).rough, "short but good")
        assertTrue(!Night(8 * 3600, 55, 50, 45).rough, "poor but long")
        assertTrue(!Night(null, null, null, null).rough)
        assertTrue(!Night(null, null, 30, null).rough, "no range to compare with")
    }

    @Test
    fun `after a rough night the hard session trades places with the next easy run that leaves days between`() {
        // Saturday's easy run is next to Sunday's long run, so there is no swap: today becomes easy.
        val wednesday = input(day(16), doneBut(day(16)), lowHrv)
        assertEquals(listOf("t1 easy Time(seconds=2700)"), moves(PlanAdvisor.advise(wednesday)))

        val friday = calendar.map { if (it.id == "e2") it.copy(scheduledOn = day(18)) else it }
        val advice = PlanAdvisor.advise(input(day(16), doneBut(day(16), workouts = friday), lowHrv))
        assertEquals(AdviceKind.EASE_TODAY, advice?.kind)
        assertEquals(listOf("t1 to 18", "e2 to 16"), moves(advice))
    }

    @Test
    fun `a rough night says nothing about an easy day, a race, a run already done or an answered question`() {
        assertNull(PlanAdvisor.advise(input(day(15), night = lowHrv)))
        assertNull(PlanAdvisor.advise(input(day(16), doneBut(day(16)), lowHrv, ranToday = true)))
        assertNull(PlanAdvisor.advise(input(day(16), doneBut(day(16)), lowHrv, answered = mapOf(PlanAdvisor.easeSubject(day(16)) to day(16)))))
        assertNull(PlanAdvisor.advise(input(day(16), doneBut(day(16)), night = null)))
        assertNull(PlanAdvisor.advise(input(day(16), listOf(w("r", day(16), WorkoutRole.RACE)), lowHrv)))
        assertNull(PlanAdvisor.advise(input(day(16), listOf(w("own", day(16), WorkoutRole.THRESHOLD, planId = null)), lowHrv)), "your own workouts are yours")
    }

    @Test
    fun `a missed hard session moves to the first free day that isn't a rest day or next to a demanding one`() {
        // Missed on Wednesday, today Thursday: free, Friday is a rest day anyway.
        val advice = PlanAdvisor.advise(input(day(17), doneBut(day(17), "t1")))
        assertEquals(AdviceKind.MISSED_RUN, advice?.kind)
        assertEquals(listOf("t1 to 17"), moves(advice))
        // With a run today already, only days next to the long run are left before Monday, and Tuesday is next to intervals.
        val late = PlanAdvisor.advise(input(day(17), doneBut(day(17), "t1"), ranToday = true))
        assertEquals(AdviceKind.DROP_MISSED, late?.kind)
        assertEquals(listOf("t1 skipped"), moves(late))
        assertEquals(AdviceKind.DROP_MISSED, PlanAdvisor.advise(input(day(17), doneBut(day(17), "t1"), lowHrv))?.kind, "not today after a rough night")
    }

    @Test
    fun `a missed long run takes an easy run's place, but never in an easier week`() {
        // Missed on Sunday; Monday is a rest day, Tuesday next to Wednesday's intervals.
        val soon = calendar.map { if (it.id == "t2") it.copy(scheduledOn = day(24)) else it }
        val missed = doneBut(day(21), "l1", workouts = soon)
        assertEquals(listOf("l1 to 22", "e3 skipped"), moves(PlanAdvisor.advise(input(day(21), missed))))
        assertEquals(AdviceKind.DROP_MISSED, PlanAdvisor.advise(input(day(21), missed, phases = mapOf(day(21) to TrainingPhase.RECOVERY)))?.kind)
        assertEquals(AdviceKind.DROP_MISSED, PlanAdvisor.advise(input(day(21), doneBut(day(21), "l1")))?.kind)
    }

    @Test
    fun `a missed easy run, one that may have been done, and an old one are left alone`() {
        assertNull(PlanAdvisor.advise(input(day(16), doneBut(day(16), "e1"))))
        assertNull(PlanAdvisor.advise(input(day(17), doneBut(day(17), "t1").map { if (it.id == "t1") it.copy(suggestedActivityId = "a") else it })))
        assertNull(PlanAdvisor.advise(input(day(22), doneBut(day(22), "t1"))))
        assertNull(PlanAdvisor.advise(input(day(17), doneBut(day(17), "t1"), answered = mapOf(PlanAdvisor.missedSubject("t1") to day(17)))))
    }

    @Test
    fun `nothing moves close before the race`() {
        val race = listOf(w("t1", day(16), WorkoutRole.INTERVALS), w("e", day(18)), w("r", day(21), WorkoutRole.RACE))
        assertEquals(AdviceKind.DROP_MISSED, PlanAdvisor.advise(input(day(17), race))?.kind)
    }

    @Test
    fun `three sessions off the same way change the paces, half as much and at most ten seconds`() {
        fun sessions(vararg off: Double, calm: Boolean = true) = off.mapIndexed { i, o -> PaceSession(day(1 + 3 * i), o, calm) }
        val today = day(15)
        val faster = assertNotNull(PlanAdvisor.advise(input(today, sessions = sessions(-9.0, -11.0, -10.0))))
        assertEquals(AdviceKind.FASTER_PACES, faster.kind)
        assertEquals(270, faster.paces?.tempo)
        assertEquals(250, faster.paces?.interval)
        assertEquals(330, faster.paces?.easy, "easy stays easy")
        assertEquals(285, PlanAdvisor.advise(input(today, sessions = sessions(40.0, 30.0, 50.0)))?.paces?.tempo)

        assertNull(PlanAdvisor.advise(input(today, sessions = sessions(-9.0, -11.0, -10.0, calm = false))), "fast, but at a high or unknown heart rate")
        assertNull(PlanAdvisor.advise(input(today, sessions = sessions(-9.0, 2.0, -10.0))))
        assertNull(PlanAdvisor.advise(input(today, sessions = sessions(-9.0, -11.0))))
        assertNull(PlanAdvisor.advise(input(today, sessions = sessions(-9.0, -11.0, -10.0), answered = mapOf(PlanAdvisor.pacesSubject("p") to day(4)))), "asked before: three new ones first")
    }

    @Test
    fun `a session counts its steps at the plan's paces, with their heart rate`() {
        fun step(target: Int, secondsPerKm: Double, hr: Int?, seconds: Double = 480.0, intent: StepIntent = StepIntent.ACTIVE) = StepComparisonDto(
            0, 0, intent = intent, duration = StepDuration.Time(480), target = StepTarget.Pace(target, 5),
            actual = StepActualDto(0.0, seconds, avgSpeedMps = 1000 / secondsPerKm, avgHr = hr), completed = true,
        )
        val s = assertNotNull(PlanAdvisor.session(day(2), listOf(step(330, 300.0, 120, intent = StepIntent.WARMUP), step(275, 265.0, 165), step(275, 267.0, 168)), inputs, 190))
        assertEquals(-9.0, s.offBy, 0.01)
        assertTrue(s.calm)
        assertEquals(false, PlanAdvisor.session(day(2), listOf(step(275, 265.0, 180)), inputs, 190)?.calm)
        assertEquals(false, PlanAdvisor.session(day(2), listOf(step(275, 265.0, null)), inputs, 190)?.calm)
        assertEquals(false, PlanAdvisor.session(day(2), listOf(step(275, 265.0, 150)), inputs, null)?.calm)
        assertNull(PlanAdvisor.session(day(2), listOf(step(255, 200.0, 150, seconds = 20.0)), inputs, 190), "strides")
        assertNull(PlanAdvisor.session(day(2), listOf(step(290, 280.0, 150)), inputs, 190), "race pace says nothing about these")
    }

    @Test
    fun `new paces reach every step at the old ones, but not the goal's race pace`() {
        val old = PlanAdvisor.pacesOf(inputs)!!
        val new = old.copy(tempo = 270, interval = 250)
        val d = WorkoutDefinition(sport = Sport.RUNNING, name = "Mixed", steps = listOf(at(330, 10), WorkoutStep.Repeat(3, listOf(at(275, 5), at(255, 2))), at(301, 5)))
        val paces = { x: WorkoutDefinition -> x.steps.flatMap { if (it is WorkoutStep.Repeat) it.steps else listOf(it) }.map { ((it as WorkoutStep.Single).target as StepTarget.Pace).secondsPerKm } }
        assertEquals(listOf(330, 270, 250, 301), paces(PlanAdvisor.repaced(d, old, new)))
        assertEquals(d.copy(name = "4 × 5 min at race pace"), PlanAdvisor.repaced(d.copy(name = "4 × 5 min at race pace"), old, new))
    }

    @Test
    fun `a break clears its days and the way back depends on how long it was`() {
        fun plan(from: Int, days: Int, sick: Boolean = false) = BreakPlanner.plan(day(from), days, sick, "p", day(31), inputs, calendar)
        val short = plan(15, 3)
        assertEquals(listOf("e1 skipped", "t1 skipped"), short.changes.map { "${it.workout.id} skipped" })
        assertNull(short.easyUntil)

        val sick = plan(15, 4, sick = true)
        assertEquals(listOf("e1", "t1"), sick.changes.filterIsInstance<PlanChange.Skip>().map { it.workout.id })
        assertEquals(listOf("e2", "l1"), sick.changes.filterIsInstance<PlanChange.Ease>().map { it.workout.id })
        assertEquals(day(20), sick.easyUntil)

        // Two weeks off would last past the 31st; from the 5th, half as long at first, then three quarters.
        val long = plan(5, 14)
        assertEquals(day(28), long.easyUntil)
        assertEquals(listOf("e2 easy Time(seconds=1200)", "l1 easy Time(seconds=2700)", "e3 easy Time(seconds=1200)"), moves(Advice(AdviceKind.EASE_TODAY, "", long.changes.filterIsInstance<PlanChange.Ease>())).take(3))
        assertEquals("l2 easy Time(seconds=4200)", moves(Advice(AdviceKind.EASE_TODAY, "", long.changes)).last())
    }

    /** What the running plan asked for and got, with the next Monday free to build it anew from. */
    private fun lately(
        weeks: List<PlannedAndRun> = emptyList(), felt: List<FeltRun> = emptyList(), wishes: PlanWishesDto = PlanWishesDto(), focus: PlanFocus? = null,
        answered: Map<String, LocalDate> = emptyMap(), missed: Boolean = false, from: LocalDate? = day(21),
    ) = AdviceInput(
        day(16), "p", day(31), inputs.copy(wishes = wishes, focus = focus), if (missed) doneBut(day(16), "t0", workouts = calendar + w("t0", day(9), WorkoutRole.THRESHOLD)) else doneBut(day(16)),
        emptyMap(), null, false, emptyList(), answered, maxHr = 190, lately = weeks, felt = felt, from = from,
    )

    private fun weeks(vararg w: Pair<Int, Int>) = w.map { (planned, run) -> PlannedAndRun(planned * 60, run * 60) }

    @Test
    fun `two weeks with much less running than planned fit the rest to what is run`() {
        val advice = PlanAdvisor.advise(lately(weeks(200 to 90, 210 to 120)))
        assertEquals(AdviceKind.FIT_TO_RUNS, advice?.kind)
        assertEquals(410 * 60 to 210 * 60, advice?.planned to advice?.ran)
        assertEquals(PlanWishesDto(), advice?.reshape?.wishes)
        assertNull(PlanAdvisor.advise(lately(weeks(200 to 150, 210 to 140))), "a run missed here and there changes nothing")
        assertNull(PlanAdvisor.advise(lately(weeks(200 to 90))), "one week says little")
        assertNull(PlanAdvisor.advise(lately(weeks(200 to 90, 210 to 120), from = null)), "nothing left to build anew")
        val subject = PlanAdvisor.fitSubject("p")
        assertNull(PlanAdvisor.advise(lately(weeks(200 to 90, 210 to 120), answered = mapOf(subject to day(3)))), "a no holds for two weeks")
        assertEquals(AdviceKind.FIT_TO_RUNS, PlanAdvisor.advise(lately(weeks(200 to 90, 210 to 120), answered = mapOf(subject to day(2))))?.kind)
    }

    private fun felt(vararg f: Pair<Int, RunFeeling>) = f.map { (d, feeling) -> FeltRun(day(d), feeling) }

    @Test
    fun `runs that felt too hard make the plan a step easier, and easy ones a step harder`() {
        val hard = felt(8 to RunFeeling.HARD, 10 to RunFeeling.RIGHT, 13 to RunFeeling.HARD)
        val easier = PlanAdvisor.advise(lately(felt = hard))
        assertEquals(AdviceKind.EASIER_PLAN, easier?.kind)
        assertEquals(PlanEffort.EASIER, easier?.reshape?.wishes?.effort)
        assertEquals(1.0, easier?.reshape?.share)
        val lowest = PlanAdvisor.advise(lately(felt = hard, wishes = PlanWishesDto(effort = PlanEffort.EASIER)))
        assertEquals(PlanEffort.EASIER to 0.9, lowest?.reshape?.let { it.wishes.effort to it.share }, "already the easiest: a tenth less running")
        assertNull(PlanAdvisor.advise(lately(felt = felt(8 to RunFeeling.HARD, 10 to RunFeeling.RIGHT, 13 to RunFeeling.RIGHT))))
        assertNull(PlanAdvisor.advise(lately(felt = felt(8 to RunFeeling.HARD, 10 to RunFeeling.HARD))), "two runs are too few to say")

        val easy = felt(8 to RunFeeling.EASY, 10 to RunFeeling.EASY, 13 to RunFeeling.EASY)
        assertEquals(PlanEffort.HARDER, PlanAdvisor.advise(lately(felt = easy))?.takeIf { it.kind == AdviceKind.HARDER_PLAN }?.reshape?.wishes?.effort)
        assertNull(PlanAdvisor.advise(lately(felt = easy, wishes = PlanWishesDto(effort = PlanEffort.HARDER))), "there is nothing harder")
        assertNull(PlanAdvisor.advise(lately(felt = easy, wishes = PlanWishesDto(hurts = true))), "never when something hurts")
        assertNull(PlanAdvisor.advise(lately(felt = easy, focus = PlanFocus.COMEBACK)), "nor on the way back")
        assertNull(PlanAdvisor.advise(lately(felt = easy, missed = true)), "nor when a run was missed")
        assertNull(PlanAdvisor.advise(lately(felt = easy, answered = mapOf(PlanAdvisor.feltSubject("p") to day(9)))), "only runs since the last answer count")
    }
}
