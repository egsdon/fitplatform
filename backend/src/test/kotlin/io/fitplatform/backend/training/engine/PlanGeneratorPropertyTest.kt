package io.fitplatform.backend.training.engine

import io.fitplatform.contracts.workout.WorkoutValidation
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.jupiter.api.Test
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The plan rules, checked on hundreds of random plans: every goal, start day, rest-day pattern, volume and fitness.
 * The seed is fixed, so a failure names an input that fails every time.
 */
class PlanGeneratorPropertyTest {
    private val plans: List<Pair<PlanInputs, GeneratedPlan>> by lazy {
        val random = Random(20261213)
        val valid = generateSequence { randomInputs(random) }.take(CASES).filter { PlanGenerator.validate(it).isEmpty() }.toList()
        assertTrue(valid.size > CASES / 2, "only ${valid.size} of $CASES random inputs were valid")
        PlanGoal.entries.forEach { goal -> assertTrue(valid.count { it.goal == goal } >= 30, "too few $goal cases") }
        valid.map { it to PlanGenerator.generate(it) }
    }

    @Test
    fun everyWorkoutIsValid() = forAll { _, plan ->
        plan.days.mapNotNull { it.workout }.forEach { w ->
            val errors = WorkoutValidation.validate(w)
            check(errors.isEmpty()) { "${w.name}: $errors" }
        }
    }

    @Test
    fun everyDayFromStartToEndOnceAndRestDaysRespected() = forAll { inputs, plan ->
        val dates = plan.days.map { it.date }
        check(dates.first() == inputs.startDate) { "starts ${dates.first()}" }
        check(dates.last() == plan.endDate) { "ends ${dates.last()}" }
        dates.zipWithNext().forEach { (a, b) -> check(a.plus(1, DateTimeUnit.DAY) == b) { "gap or repeat between $a and $b" } }
        plan.days.filter { it.kind == DayKind.WORKOUT }.forEach { check(it.date.dayOfWeek !in inputs.restDays) { "workout on rest day ${it.date}" } }
    }

    @Test
    fun raceGoalsEndWithTheRaceAfterATaper() = forAll { inputs, plan ->
        val races = plan.days.filter { it.kind == DayKind.RACE }
        if (inputs.goal.isRace) {
            check(races.size == 1 && races.single().date == inputs.raceDate && plan.endDate == inputs.raceDate) { "race ${races.map { it.date }}" }
            val phases = plan.weeks.map { it.phase }
            check(phases.last() == WeekPhase.RACE) { "last week ${phases.last()}" }
            check(phases.takeLast(inputs.goal.taperWeeks).dropLast(1).all { it == WeekPhase.TAPER }) { "taper $phases" }
            // The taper steps down: no taper week above the peak, and none above the one before it.
            val peak = plan.weeks.filter { it.phase !in setOf(WeekPhase.TAPER, WeekPhase.RACE) }.maxOf { it.trainingSeconds }
            val taper = plan.weeks.takeLast(inputs.goal.taperWeeks).map { it.trainingSeconds }
            check(taper.all { it < peak }) { "taper $taper vs peak $peak" }
            check(taper.zipWithNext().all { (a, b) -> b <= a }) { "taper not decreasing: $taper" }
        } else {
            check(races.isEmpty()) { "a race in a general plan" }
            check(plan.weeks.size == inputs.weeks) { "${plan.weeks.size} weeks" }
            check(plan.endDate.dayOfWeek == DayOfWeek.SUNDAY) { "ends on ${plan.endDate.dayOfWeek}" }
        }
    }

    @Test
    fun noWeekGrowsMoreThanTenPercentOverTheMostSoFar() = forAll { _, plan ->
        var most = plan.startWeeklySeconds
        plan.weeks.forEach { week ->
            check(week.trainingSeconds <= most * PlanGenerator.MAX_GROWTH) { "week ${week.index}: ${week.trainingSeconds} s after at most $most s" }
            most = max(most, week.trainingSeconds)
        }
    }

    @Test
    fun longRunsGrowGraduallyWithinTheCapOnTheChosenDay() = forAll { inputs, plan ->
        var longest = max(inputs.longestRecentRunSeconds, PlanGenerator.MIN_LONG)
        plan.days.filter { it.role == SessionRole.LONG }.forEach { day ->
            val s = day.estimate!!.durationSeconds!!
            check(day.date.dayOfWeek == inputs.longRunDay) { "long run on ${day.date.dayOfWeek}" }
            check(s <= inputs.goal.longRunCapSeconds) { "long run $s s over the cap" }
            check(s <= longest + PlanGenerator.LONG_STEP) { "long run $s s after at most $longest s" }
            longest = max(longest, s)
        }
    }

    @Test
    fun threeLoadingWeeksToOneEasierWeek() = forAll { _, plan ->
        val loading = setOf(WeekPhase.BASE, WeekPhase.BUILD, WeekPhase.PEAK)
        val runs = plan.weeks.map { it.phase in loading }
            .fold(mutableListOf(0)) { acc, isLoading -> if (isLoading) acc[acc.lastIndex]++ else acc += 0; acc }
            .filter { it > 0 }
        // The first block may be four weeks: the first week starts from the current volume, not a step up.
        check(runs.isEmpty() || (runs.first() <= 4 && runs.drop(1).all { it <= 3 })) { "loading blocks $runs" }
    }

    @Test
    fun runsAndHardSessionsPerWeekStayWithinTheirLimits() = forAll { inputs, plan ->
        plan.weeks.forEach { week ->
            val runs = week.days.count { it.kind == DayKind.WORKOUT }
            val hard = week.days.count { it.role == SessionRole.THRESHOLD || it.role == SessionRole.INTERVALS }
            check(runs <= inputs.runDaysPerWeek) { "week ${week.index}: $runs runs" }
            check(hard <= inputs.runDaysPerWeek - 2) { "week ${week.index}: $hard hard sessions" }
            if (week.phase == WeekPhase.BASE || week.phase == WeekPhase.RECOVERY) check(hard == 0) { "hard session in a ${week.phase} week" }
            week.days.filter { it.kind == DayKind.WORKOUT }.forEach {
                check(it.estimate!!.durationSeconds!! >= PlanGenerator.MIN_RUN) { "a ${it.estimate.durationSeconds} s run" }
            }
        }
    }

    @Test
    fun theSameInputsGiveTheSamePlan() = forAll { inputs, plan ->
        check(PlanGenerator.generate(inputs) == plan) { "a second run differed" }
    }

    private fun forAll(property: (PlanInputs, GeneratedPlan) -> Unit) {
        for ((inputs, plan) in plans) {
            try {
                property(inputs, plan)
            } catch (e: IllegalStateException) {
                fail("${e.message}\nfor $inputs")
            }
        }
    }

    private fun randomInputs(r: Random): PlanInputs {
        val goal = PlanGoal.entries.random(r)
        val start = LocalDate(2026, 1, 1).plus(r.nextInt(0, 3 * 365), DateTimeUnit.DAY)
        val runDays = r.nextInt(PlanGenerator.MIN_RUN_DAYS, PlanGenerator.MAX_RUN_DAYS + 1)
        val restDays = DayOfWeek.entries.shuffled(r).take(r.nextInt(0, 7 - runDays + 1)).toSet()
        val meters = goal.raceMeters
        return PlanInputs(
            goal = goal,
            startDate = start,
            raceDate = meters?.let { start.plus(r.nextInt(goal.minWeeks * 7 - 7, PlanGenerator.MAX_WEEKS * 7), DateTimeUnit.DAY) },
            weeks = if (meters == null) r.nextInt(goal.minWeeks, PlanGenerator.MAX_WEEKS + 1) else null,
            currentWeeklySeconds = r.nextInt(0, 10 * 3600),
            longestRecentRunSeconds = r.nextInt(0, 3 * 3600),
            runDaysPerWeek = runDays,
            restDays = restDays,
            longRunDay = (DayOfWeek.entries - restDays).random(r),
            targetTimeSeconds = meters?.takeIf { r.nextBoolean() }?.let { (it / 1000.0 * r.nextInt(180, 480)).roundToInt() },
            paces = if (r.nextBoolean()) r.nextInt(200, 420).let { tempo -> Paces(easy = tempo + r.nextInt(30, 120), tempo = tempo, interval = tempo - r.nextInt(5, 40)) } else null,
            zonePaces = if (r.nextBoolean()) mapOf(1 to 420, 2 to 390, 3 to 340, 4 to 300, 5 to 280) else emptyMap(),
            maxHr = if (r.nextBoolean()) r.nextInt(160, 205) else null,
        )
    }

    private companion object {
        const val CASES = 600
    }
}
