package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanWeakSpot
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What someone wants shows in their plan: each purpose and each wish against the same runner without it. */
class PlanShapeTest {
    /** 12 weeks from Monday 4 January 2027, 4 hours a week in 5 runs, rest Monday and Friday. */
    private val runner = PlanInputs(
        goal = PlanGoal.GENERAL_FITNESS,
        startDate = LocalDate(2027, 1, 4),
        weeks = 12,
        currentWeeklySeconds = 4 * 3600,
        longestRecentRunSeconds = 75 * 60,
        runDaysPerWeek = 5,
        restDays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
        longRunDay = DayOfWeek.SUNDAY,
        paces = Paces(easy = 330, tempo = 275, interval = 255),
    )
    private val half = runner.copy(goal = PlanGoal.HALF_MARATHON, weeks = null, raceDate = LocalDate(2027, 4, 11))

    private fun plan(focus: PlanFocus?, weeks: Int = 12, wishes: PlanWishesDto = PlanWishesDto(), from: PlanInputs = runner) =
        PlanGenerator.generate(from.copy(focus = focus, weeks = weeks, wishes = wishes))

    private val PlannedWeek.hard get() = days.filter { it.role == SessionRole.THRESHOLD || it.role == SessionRole.INTERVALS }
    private val PlannedWeek.names get() = hard.map { it.workout!!.name }
    private val GeneratedPlan.names get() = weeks.flatMap { it.names }
    private val GeneratedPlan.loading get() = weeks.filter { it.phase in setOf(WeekPhase.BASE, WeekPhase.BUILD, WeekPhase.PEAK) }
    private val GeneratedPlan.peak get() = weeks.maxOf { it.trainingSeconds }
    private val GeneratedPlan.longest get() = days.filter { it.role == SessionRole.LONG }.maxOf { it.estimate!!.durationSeconds!! }

    private fun fast(day: PlannedDay): Int {
        fun sum(steps: List<WorkoutStep>): Int = steps.sumOf { s ->
            when (s) {
                is WorkoutStep.Repeat -> s.count * sum(s.steps)
                is WorkoutStep.Single -> if (s.intent == StepIntent.ACTIVE) (s.duration as StepDuration.Time).seconds else 0
            }
        }
        return sum(day.workout!!.steps)
    }

    @Test
    fun aPlanForVo2maxHasLongEnoughHardRepeatsEveryWeekOfItsBuild() {
        val plan = plan(PlanFocus.VO2MAX, weeks = 8)
        val build = plan.weeks.filter { it.phase == WeekPhase.BUILD }
        assertEquals(5, build.size, "two weeks of base, one easier week, the rest build: ${plan.weeks.map { it.phase }}")
        build.forEach { week ->
            val intervals = week.hard.single { it.workout!!.name.startsWith("Intervals") }
            assertTrue(fast(intervals) in 12 * 60..24 * 60, "${intervals.workout!!.name} in week ${week.index}")
            assertTrue(week.names.any { it.startsWith("Tempo") || it.startsWith("Threshold") }, "tempo second, from five runs: ${week.names}")
        }
        val fitness = plan(PlanFocus.FITNESS, weeks = 8)
        assertTrue(plan.names.count { it.startsWith("Intervals") } > fitness.names.count { it.startsWith("Intervals") })
        assertTrue(plan.peak < fitness.peak, "the repeats grow, so the week grows slower")
    }

    @Test
    fun aLongRunIsNotCutShorterThanTheOneAlreadyRun() {
        val used = half.copy(longestRecentRunSeconds = 110 * 60)
        fun first(inputs: PlanInputs) = PlanGenerator.generate(inputs).days.first { it.role == SessionRole.LONG }.estimate!!.durationSeconds!!
        assertEquals(110 * 60, first(used), "three eighths of the week would be 90 minutes")
        assertEquals(90 * 60, first(used.copy(currentWeeklySeconds = 3 * 3600)), "half of a small week at most")
        assertEquals(90 * 60, first(used.copy(wishes = PlanWishesDto(hurts = true))), "less when something hurts")
    }

    @Test
    fun aPlanForSpeedHasShortFastRepeatsAndHills() {
        val plan = plan(PlanFocus.SPEED, weeks = 8)
        assertTrue(plan.names.any { it.startsWith("Fast repeats") }, "${plan.names}")
        assertTrue(plan.names.any { it.startsWith("Hills") }, "${plan.names}")
        plan.weeks.filter { it.phase == WeekPhase.BUILD }.forEach { w -> assertTrue(w.names.any { it.startsWith("Fast repeats") || it.startsWith("Intervals") }, "week ${w.index}: ${w.names}") }
    }

    @Test
    fun aPlanForDistanceGetsLongerRunsThanGeneralFitness() {
        val plan = plan(PlanFocus.ENDURANCE)
        val fitness = plan(PlanFocus.FITNESS)
        assertTrue(plan.longest > 100 * 60 && plan.longest <= 150 * 60, "${plan.longest / 60} min")
        assertTrue(plan.longest > fitness.longest && plan.peak > fitness.peak)
        assertTrue(plan.names.none { it.startsWith("Intervals") }, "${plan.names}")
    }

    @Test
    fun stayingFitNeverAsksForMoreAndKeepsOneFastRunAWeek() {
        val plan = plan(PlanFocus.MAINTAIN)
        assertTrue(plan.peak <= runner.currentWeeklySeconds, "${plan.weeks.map { it.trainingSeconds / 60 }}")
        assertTrue(plan.loading.all { it.trainingSeconds >= runner.currentWeeklySeconds * 0.9 }, "${plan.weeks.map { it.trainingSeconds / 60 }}")
        plan.loading.drop(1).forEach { assertEquals(1, it.hard.size, "week ${it.index}") }
        assertTrue(plan.names.any { it.startsWith("Intervals") } && plan.names.any { it.startsWith("Tempo") || it.startsWith("Threshold") }, "${plan.names}")
    }

    @Test
    fun comingBackStartsLowAndEasyAndEndsAtTheUsualWeek() {
        fun back(away: TimeAway) = PlanGenerator.generate(
            runner.copy(focus = PlanFocus.COMEBACK, weeks = 16, away = away, usualWeeklySeconds = 5 * 3600, currentWeeklySeconds = 0, longestRecentRunSeconds = 0),
        )
        val starts = TimeAway.entries.map { back(it).weeks.first().trainingSeconds }
        assertTrue(starts == starts.sortedDescending() && starts.first() <= 3 * 3600, "the longer away, the lower: ${starts.map { it / 60 }}")
        TimeAway.entries.zip(listOf(2, 3, 4)).forEach { (away, quiet) ->
            val loading = back(away).weeks.filter { it.phase != WeekPhase.RECOVERY }
            assertTrue(loading.all { it.hard.isEmpty() == (it.index < quiet) }, "$away: ${loading.map { it.index to it.names }}")
        }
        TimeAway.entries.map(::back).forEach { plan ->
            assertTrue(plan.weeks.all { it.trainingSeconds <= 5 * 3600 && it.hard.size <= 1 }, "never past the usual week")
        }
        val long = back(TimeAway.LONGER)
        val (walking, running) = long.weeks.flatMap { w -> w.days.filter { it.kind == DayKind.WORKOUT }.map { w.index to it.workout!!.name } }.partition { "Walk and run" in it.second }
        assertTrue(walking.isNotEmpty() && walking.all { it.first < 2 } && running.all { it.first >= 2 }, "two weeks of walking and running: $walking")
        assertTrue(back(TimeAway.WEEKS).days.none { "Walk" in (it.workout?.name ?: "") })
    }

    @Test
    fun howHardItMayBeSetsGrowthAndHarderRuns() {
        for (inputs in listOf(runner, half)) {
            val (easier, balanced, harder) = PlanEffort.entries.map { PlanGenerator.generate(inputs.copy(wishes = PlanWishesDto(effort = it), runDaysPerWeek = 4)) }
            assertTrue(easier.peak < balanced.peak && balanced.peak <= harder.peak, "${inputs.goal}: ${listOf(easier, balanced, harder).map { it.peak / 60 }}")
            assertTrue(easier.weeks.all { it.hard.size <= 1 }, "${inputs.goal}: one at most")
            assertTrue(easier.names.size <= balanced.names.size && balanced.names.size < harder.names.size, "${inputs.goal}: ${listOf(easier, balanced, harder).map { it.names.size }}")
            assertTrue(harder.weeks.filter { it.phase == WeekPhase.BUILD }.any { it.hard.size == 2 }, "${inputs.goal}: two in the build")
        }
        assertEquals(PlanGenerator.generate(half), PlanGenerator.generate(half.copy(wishes = PlanWishesDto(effort = PlanEffort.BALANCED))))
    }

    @Test
    fun whatIsHarderGetsMoreOfThePlan() {
        // A long run as long as the week allows: that is where its part of the week shows.
        val four = half.copy(runDaysPerWeek = 4, currentWeeklySeconds = 150 * 60)
        val (speed, distance) = listOf(PlanWeakSpot.SPEED, PlanWeakSpot.DISTANCE).map { PlanGenerator.generate(four.copy(wishes = PlanWishesDto(weakSpot = it))) }
        fun GeneratedPlan.quick() = names.count { it.startsWith("Intervals") || it.startsWith("Fast") || it.startsWith("Hills") }
        assertTrue(speed.quick() > distance.quick(), "${speed.names} / ${distance.names}")
        fun GeneratedPlan.longs() = days.filter { it.role == SessionRole.LONG }.sumOf { it.estimate!!.durationSeconds!! }
        assertTrue(distance.longs() > speed.longs(), "a longer long run")
    }

    @Test
    fun whenSomethingHurtsThreeWeeksAreQuietAndNothingIsASprint() {
        for (inputs in listOf(runner.copy(focus = PlanFocus.SPEED), half)) {
            val plan = PlanGenerator.generate(inputs.copy(wishes = PlanWishesDto(hurts = true, effort = PlanEffort.HARDER)))
            assertTrue(plan.weeks.take(3).all { it.hard.isEmpty() }, "${plan.weeks.map { it.names }}")
            assertTrue(plan.weeks.drop(3).any { it.hard.isNotEmpty() } && plan.weeks.all { it.hard.size <= 1 })
            val names = plan.days.mapNotNull { it.workout?.name }
            assertTrue(names.none { it.startsWith("Hills") || it.startsWith("Fast") || "strides" in it }, "$names")
            fun GeneratedPlan.all() = weeks.sumOf { it.trainingSeconds }
            assertTrue(plan.all() < PlanGenerator.generate(inputs).all(), "it grows slower, whatever the effort asked for")
        }
    }

    @Test
    fun withoutHillsTheirPlaceGoesToFastRepeatsOnTheFlat() {
        val with = plan(null)
        val without = plan(null, wishes = PlanWishesDto(hills = false))
        assertTrue(with.names.any { it.startsWith("Hills") })
        assertEquals(with.names.count { it.startsWith("Hills") }, without.names.count { it.startsWith("Fast repeats") })
        assertTrue(without.names.none { it.startsWith("Hills") })
    }

    @Test
    fun noRunButTheLongOneIsLongerThanThereIsTimeFor() {
        val limit = 45 * 60
        for (inputs in listOf(runner.copy(focus = PlanFocus.VO2MAX), runner.copy(focus = PlanFocus.SPEED), half, half.copy(goal = PlanGoal.MARATHON, currentWeeklySeconds = 6 * 3600))) {
            val plan = PlanGenerator.generate(inputs.copy(wishes = PlanWishesDto(maxRunSeconds = limit)))
            plan.days.filter { it.kind == DayKind.WORKOUT && it.role != SessionRole.LONG }.forEach {
                assertTrue(it.estimate!!.durationSeconds!! <= limit, "${it.workout!!.name} takes ${it.estimate.durationSeconds!! / 60} min")
                val first = it.workout.steps.first() as? WorkoutStep.Single
                if (first?.intent == StepIntent.WARMUP && plan.weeks.last().phase != WeekPhase.RACE) assertEquals(StepDuration.Time(15 * 60), first.duration, "the warm-up stays")
            }
            assertTrue(plan.names.size >= 4, "harder runs still fit: ${plan.names}")
        }
    }

    @Test
    fun theRestOfAPlanIsBuiltAnewFromWhatIsRunNow() {
        val whole = PlanGenerator.generate(half)
        val rest = PlanGenerator.generate(half.copy(fromWeek = 5, currentWeeklySeconds = 2 * 3600, longestRecentRunSeconds = 50 * 60))
        assertEquals(whole.weeks.drop(5).map { it.startsOn to it.phase }, rest.weeks.map { it.startsOn to it.phase }, "same weeks and phases")
        assertEquals((5..whole.weeks.last().index).toList(), rest.weeks.map { it.index })
        assertEquals(half.raceDate, rest.endDate)
        assertTrue(rest.weeks.first().trainingSeconds <= 2 * 3600)
        assertTrue(rest.days.first { it.role == SessionRole.LONG }.estimate!!.durationSeconds!! <= 55 * 60)
        // In the last weeks the taper still steps down, from what is run now.
        val taper = PlanGenerator.generate(half.copy(fromWeek = whole.weeks.size - 2, currentWeeklySeconds = 4 * 3600))
        assertEquals(listOf(WeekPhase.TAPER, WeekPhase.RACE), taper.weeks.map { it.phase })
        assertTrue(taper.weeks.first().trainingSeconds in 2 * 3600..4 * 3600 && taper.weeks.last().trainingSeconds < taper.weeks.first().trainingSeconds)
    }

    @Test
    fun quietWeeksCanStartInTheMiddleOfAPlan() {
        val monday = half.startDate.plus(4 * 7, DateTimeUnit.DAY)
        val rest = PlanGenerator.generate(half.copy(fromWeek = 4, wishes = PlanWishesDto(hurts = true), quietUntil = monday.plus(21, DateTimeUnit.DAY)))
        assertTrue(rest.weeks.take(3).all { it.hard.isEmpty() } && rest.weeks.drop(3).any { it.hard.isNotEmpty() }, "${rest.weeks.map { it.names }}")
    }

    @Test
    fun answersThatDontFitAreExplained() {
        fun codes(inputs: PlanInputs) = PlanGenerator.validate(inputs).map { "${it.field}:${it.code}" }
        assertEquals(listOf("focus:NOT_FOR_GOAL"), codes(half.copy(focus = PlanFocus.VO2MAX)))
        assertEquals(listOf("away:REQUIRED", "usualWeeklySeconds:REQUIRED"), codes(runner.copy(focus = PlanFocus.COMEBACK)))
        assertEquals(listOf("usualWeeklySeconds:OUT_OF_RANGE"), codes(runner.copy(focus = PlanFocus.COMEBACK, away = TimeAway.WEEKS, usualWeeklySeconds = 21 * 3600)))
        assertEquals(listOf("wishes.maxRunSeconds:OUT_OF_RANGE"), codes(runner.copy(wishes = PlanWishesDto(maxRunSeconds = 20 * 60))))
    }
}
