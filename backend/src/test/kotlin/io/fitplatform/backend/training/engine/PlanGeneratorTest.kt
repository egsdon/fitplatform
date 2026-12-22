package io.fitplatform.backend.training.engine

import io.fitplatform.backend.training.engine.WeekPhase.BASE
import io.fitplatform.backend.training.engine.WeekPhase.BUILD
import io.fitplatform.backend.training.engine.WeekPhase.PEAK
import io.fitplatform.backend.training.engine.WeekPhase.RACE
import io.fitplatform.backend.training.engine.WeekPhase.RECOVERY
import io.fitplatform.backend.training.engine.WeekPhase.TAPER
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.roundToInt

class PlanGeneratorTest {
    /** 12 weeks to a half marathon on Sunday 28 March 2027, from 3 h a week, 4 runs, rest Monday and Friday. */
    private val half = PlanInputs(
        goal = PlanGoal.HALF_MARATHON,
        startDate = LocalDate(2027, 1, 4),
        raceDate = LocalDate(2027, 3, 28),
        currentWeeklySeconds = 3 * 3600,
        longestRecentRunSeconds = 75 * 60,
        runDaysPerWeek = 4,
        restDays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
        longRunDay = DayOfWeek.SUNDAY,
        targetTimeSeconds = 6300,
        paces = Paces(easy = 330, tempo = 275, interval = 255),
    )

    private val plan = PlanGenerator.generate(half)

    private fun PlannedWeek.layout() = days.joinToString(" | ") { d ->
        "${d.date.dayOfWeek.name.take(3)} " + (d.workout?.let { "${it.name} ${WorkoutText.time(d.estimate!!.durationSeconds ?: 0)}" } ?: d.kind.name)
    }

    @Test
    fun phasesThreeToOneThenTaperAndRace() {
        // 12 weeks; the last two are taper and race. Of the 10 before: base 3, build 4, peak 3, with recovery weeks
        // every fourth week counted back from the taper (weeks 7 and 3).
        assertEquals(
            listOf(BASE, BASE, RECOVERY, BUILD, BUILD, BUILD, RECOVERY, PEAK, PEAK, PEAK, TAPER, RACE),
            plan.weeks.map { it.phase },
        )
    }

    @Test
    fun theFirstWeekWorkedOutByHand() {
        // 3 h over 4 runs: a half marathon's long run is 45 % of it, 81 min, rounded down to 80 (75 + 10 % allows 82).
        // The other 100 min is 20 five-minute units over 3 easy runs: 35, 35 and 30, the longest on Wednesday, furthest from the long run. The first easy run
        // carries strides (paces are known). Monday and Friday are rest days; Saturday is not a run day.
        assertEquals(
            "MON REST | TUE Easy run + strides 30 min | WED Easy run 35 min | THU Easy run 35 min | FRI REST | SAT REST | SUN Long run 1 h 20 min",
            plan.weeks[0].layout(),
        )
        assertEquals(180 * 60, plan.weeks[0].trainingSeconds)
    }

    @Test
    fun peakWeeksPutHardSessionsApartAndRacePaceIntoTheLongRun() {
        // Every other long run ends at race pace; the week between has the second hard session.
        val peak = plan.weeks[8]
        assertTrue(plan.weeks[8].days.single { it.role == SessionRole.LONG }.workout!!.name == "Long run")
        val hard = peak.days.filter { it.role == SessionRole.THRESHOLD || it.role == SessionRole.INTERVALS }
        // Tuesday and Thursday: two days apart and from the long run, rather than Tuesday and Wednesday.
        assertEquals(listOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), hard.map { it.date.dayOfWeek })
        val long = plan.weeks[7].days.single { it.role == SessionRole.LONG }.workout!!
        val racePace = (long.steps.last() as WorkoutStep.Single).target as StepTarget.Pace
        assertEquals(299, racePace.secondsPerKm, "1:45:00 for 21.097 km is 4:59 per km")
        assertTrue(long.name.startsWith("Long run, last"), long.name)
    }

    @Test
    fun eachDistanceHasItsOwnSessions() {
        fun plan(goal: PlanGoal, weeks: Int) = PlanGenerator.generate(half.copy(goal = goal, raceDate = half.startDate.plus(weeks * 7 - 1, DateTimeUnit.DAY), currentWeeklySeconds = 4 * 3600, targetTimeSeconds = null))
        fun GeneratedPlan.names(phase: WeekPhase) = weeks.filter { it.phase == phase }.flatMap { it.days }.mapNotNull { d -> d.workout?.name?.takeIf { d.role != SessionRole.EASY && it != "Long run" } }
        val five = plan(PlanGoal.FIVE_K, 10)
        assertTrue(five.names(BASE).any { it.startsWith("Hills") }, "${five.names(BASE)}")
        assertEquals(listOf("6 × 3 min at 5K effort", "4 × 5 min at 5K effort"), five.names(PEAK).filter { "effort" in it })
        assertEquals(listOf("6 × 5 min at 10K effort", "5 × 6 min at 10K effort", "4 × 8 min at 10K effort"), plan(PlanGoal.TEN_K, 12).names(PEAK).filter { "effort" in it })
        assertTrue(plan(PlanGoal.HALF_MARATHON, 14).names(PEAK).any { it == "Long run, last 40 min at half marathon effort" })
        val marathon = plan(PlanGoal.MARATHON, 18)
        assertTrue(marathon.names(PEAK).any { it.startsWith("Long run, last 1 h") && it.endsWith("at marathon effort") }, "${marathon.names(PEAK)}")
        // The longest run is three weeks before the marathon; two weeks before, it is a third shorter.
        val longs = marathon.days.filter { it.role == SessionRole.LONG }.map { it.estimate!!.durationSeconds!! / 60 }
        assertEquals(listOf(175, 120, 95), longs.takeLast(3))
    }

    @Test
    fun theRaceIsTheLastDayAtGoalPace() {
        val race = plan.days.last()
        assertEquals(LocalDate(2027, 3, 28), race.date)
        assertEquals(DayKind.RACE, race.kind)
        assertEquals("21.1 km @ 4:59/km", WorkoutText.summary(race.workout!!, UnitSystem.METRIC))
        // No run the day before the race.
        assertEquals(DayKind.REST, plan.days[plan.days.size - 2].kind)
    }

    @Test
    fun chosenPacesAreWhatSessionsAimAt() {
        fun singles(steps: List<WorkoutStep>): List<WorkoutStep.Single> = steps.flatMap { if (it is WorkoutStep.Repeat) singles(it.steps) else listOf(it as WorkoutStep.Single) }
        fun targets(role: SessionRole) = plan.days.filter { it.role == role }.flatMap { singles(it.workout!!.steps) }.filter { it.intent == StepIntent.ACTIVE }.map { it.target }.toSet()
        assertTrue(StepTarget.Pace(330, WorkoutLibrary.EASY_TOLERANCE) in targets(SessionRole.EASY))
        assertTrue(StepTarget.Pace(275, WorkoutLibrary.PACE_TOLERANCE) in targets(SessionRole.THRESHOLD))
        assertTrue(StepTarget.Pace(255, WorkoutLibrary.PACE_TOLERANCE) in targets(SessionRole.INTERVALS))
        // The race's pace is the target time's.
        assertEquals((6300 / 21.097).roundToInt(), plan.goalPaceSecondsPerKm)
    }

    @Test
    fun withoutPacesSessionsUseHeartRateZones() {
        val zones = PlanGenerator.generate(half.copy(paces = null, targetTimeSeconds = null))
        val threshold = zones.days.first { it.role == SessionRole.THRESHOLD }.workout!!
        assertTrue("HR zone 4" in WorkoutText.summary(threshold, UnitSystem.METRIC), WorkoutText.summary(threshold, UnitSystem.METRIC))
        val easy = zones.days.first { it.role == SessionRole.EASY }.workout!!
        assertTrue("HR zone 2" in WorkoutText.summary(easy, UnitSystem.METRIC), WorkoutText.summary(easy, UnitSystem.METRIC))
        assertEquals(null, zones.goalPaceSecondsPerKm)
        assertTrue(zones.warnings.any { it.code == "NO_PACES" })
        assertTrue(zones.days.none { it.workout?.name?.contains("strides") == true }, "strides need a pace")
    }

    @Test
    fun aRunnerStartingFromLittleGetsAFloorAndAWarning() {
        val beginner = PlanGenerator.generate(half.copy(currentWeeklySeconds = 30 * 60, longestRecentRunSeconds = 0))
        assertEquals(PlanGenerator.MIN_START_WEEKLY, beginner.startWeeklySeconds)
        assertEquals(listOf("LOW_START", "LIGHT_PEAK"), beginner.warnings.map { it.code }.filter { it in setOf("LOW_START", "LIGHT_PEAK") })
    }

    @Test
    fun invalidInputsAreExplainedFieldByField() {
        fun codes(inputs: PlanInputs) = PlanGenerator.validate(inputs).map { "${it.field}:${it.code}" }
        assertEquals(emptyList(), codes(half))
        assertEquals(listOf("raceDate:TOO_SOON"), codes(half.copy(raceDate = LocalDate(2027, 2, 14))))
        assertEquals(listOf("startDate:TOO_EARLY"), codes(half.copy(raceDate = LocalDate(2028, 6, 25))))
        assertEquals(listOf("raceDate:BEFORE_START"), codes(half.copy(raceDate = LocalDate(2026, 12, 1))))
        assertEquals(listOf("restDays:TOO_MANY"), codes(half.copy(restDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))))
        assertEquals(listOf("longRunDay:IS_REST_DAY"), codes(half.copy(longRunDay = DayOfWeek.MONDAY)))
        assertEquals(listOf("targetTimeSeconds:OUT_OF_RANGE"), codes(half.copy(targetTimeSeconds = 2400)))
        assertEquals(listOf("runDaysPerWeek:OUT_OF_RANGE"), codes(half.copy(runDaysPerWeek = 7)))
        val general = half.copy(goal = PlanGoal.GENERAL_FITNESS, raceDate = null, targetTimeSeconds = null)
        assertEquals(listOf("weeks:OUT_OF_RANGE"), codes(general))
        assertEquals(emptyList(), codes(general.copy(weeks = 8)))
    }
}
