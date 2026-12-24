package io.fitplatform.shared

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.plan.StepActualDto
import io.fitplatform.contracts.api.plan.StepComparisonDto
import io.fitplatform.contracts.api.plan.TargetMetric
import io.fitplatform.contracts.api.plan.TargetRangeDto
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.designsystem.DayState
import io.fitplatform.domain.CalendarDay
import io.fitplatform.domain.Volume
import io.fitplatform.shared.activities.MapBounds
import io.fitplatform.shared.activities.MapFrame
import io.fitplatform.shared.calendar.TargetChart
import io.fitplatform.shared.calendar.WorkoutStart
import io.fitplatform.shared.calendar.WorkoutWords
import io.fitplatform.shared.calendar.blocks
import io.fitplatform.shared.calendar.dayGlance
import io.fitplatform.shared.calendar.phaseStarts
import io.fitplatform.shared.calendar.suggestedName
import io.fitplatform.shared.calendar.thisWeekWords
import io.fitplatform.shared.calendar.leavesOut
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.calendar.startPace
import io.fitplatform.shared.calendar.weekWords
import io.fitplatform.shared.calendar.wheelValues
import io.fitplatform.shared.profile.Zone
import io.fitplatform.shared.profile.Zones
import io.fitplatform.shared.profile.initials
import io.fitplatform.shared.profile.dayOf
import io.fitplatform.shared.profile.tenthsOf
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The values people pick from, and the short words that say what they picked. */
class PickersTest {
    @Test
    fun anEasyStepStartsFromAnEasyPace() {
        assertEquals(273, startPace(273, easy = false))
        assertEquals(340, startPace(273, easy = true))
    }

    @Test
    fun aWheelKeepsAValueThatIsNotOneOfItsSteps() {
        assertEquals(listOf(0, 5, 10, 12, 15), wheelValues(0..15, 5, 12))
        assertEquals(listOf(0, 5, 10), wheelValues(0..10, 5, 10, -1))
    }

    @Test
    fun inKosovoTheTimeZoneIsKosovo() {
        val shared = "Europe/Belgrade"
        fun zones(country: String?, language: String? = "en") = Zones(country, language, "Kosovo", "Central Europe")
        fun name(id: String, country: String? = null, language: String? = "en") = zones(country, language).name(id)
        assertEquals("New York", name("America/New_York"))
        assertEquals("UTC", name("UTC"))
        assertEquals("Kosovo", name(shared, "xk"))
        assertEquals("Kosovo", name(shared, "AL", "sq"))
        assertEquals("Belgrade", name(shared, "RS"))
        assertEquals("Central Europe", name(shared, "US"), "whose it is isn't known")
        assertEquals(listOf(Zone("Kosovo", shared, "XK"), Zone("Paris", "Europe/Paris")), zones("XK").toPick(listOf(shared, "Europe/Paris")))
        assertEquals(listOf("Belgrade", "Kosovo", "Paris"), zones(null).toPick(listOf(shared, "Europe/Paris")).map { it.name })
    }

    @Test
    fun datesAndNumbersOfAProfile() {
        assertEquals(LocalDate(2027, 2, 28), dayOf(2027, 2, 31))
        assertEquals(LocalDate(2028, 2, 29), dayOf(2028, 2, 31))
        assertEquals(LocalDate(1995, 12, 31), dayOf(1995, 12, 31))
        assertEquals(583, tenthsOf(58.3, usual = 70))
        assertEquals(700, tenthsOf(null, usual = 70))
        assertEquals("RK", initials("Robin van der Kamp"))
        assertEquals("A", initials(" Ada "))
        assertEquals("", initials(""))
    }

    @Test
    fun aPlansPhasesBeginWhereTheyChange() {
        val (base, build) = TrainingPhase.BASE to TrainingPhase.BUILD
        assertEquals(listOf(0 to base, 3 to build, 5 to base), phaseStarts(listOf(base, base, null, build, build, base)))
        assertEquals(emptyList(), phaseStarts(emptyList()))
        val rest = TrainingPhase.RECOVERY
        assertEquals(listOf(0 to base, 3 to build), phaseStarts(listOf(base, rest, base, build, rest, build)), "recovery weeks do not start a phase again")
    }
}

class WorkoutWordsTest {
    private fun step(intent: StepIntent, duration: StepDuration, target: StepTarget = StepTarget.Open) = WorkoutStep.Single(intent, duration, target)
    private fun running(steps: List<WorkoutStep>) = WorkoutDefinition(sport = Sport.RUNNING, name = "", steps = steps)

    @Test
    fun stepsInAFewWords() {
        assertEquals("800 m", WorkoutWords.length(StepDuration.Distance(800)).english())
        assertEquals("45 s", WorkoutWords.length(StepDuration.Time(45)).english())
        assertEquals("12 reps", WorkoutWords.length(StepDuration.Reps(12)).english())
        val pace = StepTarget.Pace(250, toleranceSeconds = 5)
        assertEquals("4:05 to 4:15", WorkoutWords.target(pace, Sport.RUNNING, UnitSystem.METRIC)?.english())
        assertEquals("6:34 to 6:50", WorkoutWords.target(pace, Sport.RUNNING, UnitSystem.IMPERIAL)?.english())
        assertEquals("zone 2", WorkoutWords.target(StepTarget.HeartRateZone(2), Sport.RUNNING, UnitSystem.METRIC)?.english())
        assertNull(WorkoutWords.target(StepTarget.Open, Sport.RUNNING, UnitSystem.METRIC))
        assertEquals("easy", WorkoutWords.targetOrNone(step(StepIntent.WARMUP, StepDuration.Time(600)), Sport.RUNNING, UnitSystem.METRIC).english())
        assertEquals("no target", WorkoutWords.targetOrNone(step(StepIntent.ACTIVE, StepDuration.Time(600)), Sport.RUNNING, UnitSystem.METRIC).english())
    }

    @Test
    fun aNewWorkoutStartsAtYourPacesOrByHeartRate() {
        val known = WorkoutStart.INTERVALS.steps(mapOf(5_000 to 255))
        val fast = (known[1] as WorkoutStep.Repeat).steps[0] as WorkoutStep.Single
        assertEquals(StepTarget.Pace(255, toleranceSeconds = 5), fast.target)
        val unknown = (WorkoutStart.INTERVALS.steps()[1] as WorkoutStep.Repeat).steps[0] as WorkoutStep.Single
        assertEquals(StepTarget.HeartRateZone(5), unknown.target)
        assertTrue(WorkoutStart.entries.all { it.steps().isNotEmpty() })
        assertEquals(12, running(WorkoutStart.INTERVALS.steps()).blocks().sumOf { it.size }, "warm-up, 5 times two, cool-down")
    }

    @Test
    fun aWorkoutIsNamedAfterWhatItIs() {
        assertEquals("5 × 800 m", suggestedName(running(WorkoutStart.INTERVALS.steps()), WorkoutStart.INTERVALS).english())
        assertEquals("Easy run", suggestedName(running(WorkoutStart.EASY.steps()), WorkoutStart.EASY).english())
        assertEquals("Run, 30 min", suggestedName(running(WorkoutStart.BLANK.steps()), WorkoutStart.BLANK).english())
    }

    @Test
    fun theChartSetsWhatWasRunAgainstItsTargets() {
        fun part(index: Int, range: TargetRangeDto?, speed: Double?) = StepComparisonDto(
            index = index, stepIndex = index, intent = StepIntent.ACTIVE, duration = StepDuration.Distance(800), target = StepTarget.Open,
            targetRange = range, actual = speed?.let { StepActualDto(0.0, 200.0, 800.0, it) }, completed = speed != null,
        )
        val target = TargetRangeDto(TargetMetric.SPEED, 3.9, 4.1)
        val chart = assertNotNull(TargetChart.of(listOf(part(0, null, 2.8), part(1, target, 4.0), part(2, target, null))))
        assertEquals(listOf(2.8, 4.0, null), chart.steps.map { it.average })
        assertTrue(chart.lowest < 2.8 && chart.highest > 4.1)
        assertEquals(264.0, chart.steps[2].seconds, "not run: as long as it would about take")
        assertNull(TargetChart.of(listOf(part(0, null, 2.8), part(1, target, null))), "nothing to set against a target")
    }
}

class WeekGlanceTest {
    private val today = LocalDate(2026, 12, 9)
    private val monday = LocalDate(2026, 12, 7)
    private fun day(date: LocalDate, restDay: Boolean = false) = CalendarDay(date, emptyList(), emptyList(), restDay)

    @Test
    fun aDaySaysHowFarItWentOrIsMeantToGo() {
        val ran = day(monday).copy(activities = listOf(aRun("a", "2026-12-07T06:00:00Z"), aRun("s", "2026-12-07T17:00:00Z", Sport.STRENGTH)))
        dayGlance(ran, today, UnitSystem.METRIC).let { g ->
            assertEquals(DayState.DONE, g.state)
            assertEquals("5.6", g.value?.english(), "a week counts running")
        }
        val planned = day(today).copy(workouts = listOf(workout("w", today)))
        dayGlance(planned, today, UnitSystem.METRIC).let { g ->
            assertEquals(DayState.TODAY, g.state)
            assertEquals("5.4", g.value?.english())
            assertEquals(1800, g.seconds)
        }
        val strength = day(monday).copy(activities = listOf(aRun("s", "2026-12-07T17:00:00Z", Sport.STRENGTH).copy(distanceM = null, movingS = 2880.0)))
        assertEquals("48 min", dayGlance(strength, today, UnitSystem.METRIC).value?.english())
        val long = strength.copy(activities = strength.activities.map { it.copy(movingS = 5100.0) })
        assertEquals("1 h 25", dayGlance(long, today, UnitSystem.METRIC).value?.english())
        assertEquals("2 h", TrainingFormat.hoursMinutesShort(7200).english())
        assertEquals("Rest", dayGlance(day(today, restDay = true), today, UnitSystem.METRIC).value?.english())
        assertTrue(dayGlance(day(LocalDate(2026, 12, 12)), today, UnitSystem.METRIC).empty)
    }

    @Test
    fun aWeekSaysWhatIsDoneAndWhatIsLeft() {
        val week = week(monday, workout("w", LocalDate(2026, 12, 10))).copy(planned = Volume(12_000, 38_000, true), actual = Volume(7_000, 22_900, true))
        fun words(p: Pair<UiText?, UiText?>) = p.first?.english() to p.second?.english()
        assertEquals("23 km" to "5.4 to go", words(thisWeekWords(week, today, UnitSystem.METRIC)))
        assertEquals(null to "5.4 km planned", words(thisWeekWords(week.copy(actual = Volume(0, 0, true)), today, UnitSystem.METRIC)), "before the first run")
        assertEquals("23 km" to null, words(thisWeekWords(week.copy(days = emptyList()), today, UnitSystem.METRIC)), "nothing left to do")
        assertEquals("23 km" to "of 38 planned", words(weekWords(week, today, UnitSystem.METRIC)))
        // Without paces a plan is in time, and a distance is not "of" a time.
        val inTime = week.copy(planned = Volume(12_000, 0, false))
        assertEquals("23 km" to "3 h 20 min planned", words(weekWords(inTime, today, UnitSystem.METRIC)))
        assertFalse(leavesOut(inTime.planned))
        assertTrue(leavesOut(Volume(12_000, 5_000, false)))
        assertEquals("38 km" to "planned", words(weekWords(week.copy(startsOn = LocalDate(2026, 12, 14)), today, UnitSystem.METRIC)))
        assertEquals("23 km" to "run so far", words(weekWords(week(monday).copy(actual = Volume(7_000, 22_900, true)), today, UnitSystem.METRIC)))
    }
}

/** A route drawn over a picture of the map has to lie on its streets: the same projection, to the pixel. */
class MapFrameTest {
    private val size = DpSize(400.dp, 500.dp)
    private val density = Density(2f)
    private val bounds = MapBounds(south = 42.64, west = 21.12, north = 42.68, east = 21.18)

    @Test
    fun theRouteFillsTheFrameInsideItsEdges() {
        val f = MapFrame.fit(bounds, size, left = 20.dp, top = 100.dp, right = 20.dp, bottom = 60.dp)
        val northWest = f.at(bounds.north to bounds.west, density)
        val southEast = f.at(bounds.south to bounds.east, density)
        assertTrue(northWest.x >= 39.9f && northWest.y >= 199.9f, "$northWest")
        assertTrue(southEast.x <= 760.1f && southEast.y <= 880.1f, "$southEast")
        // In the middle of what the edges leave, and touching two of them.
        assertTrue(abs((northWest.x + southEast.x) / 2 - 400f) < 0.5f && abs((northWest.y + southEast.y) / 2 - 540f) < 0.5f)
        assertTrue(abs(northWest.x - 40f) < 0.5f || abs(northWest.y - 200f) < 0.5f)
    }

    @Test
    fun itsMiddleIsWhereTheMapIsAskedFor() {
        val f = MapFrame.fit(bounds, size, 0.dp, 0.dp, 0.dp, 0.dp)
        assertTrue(abs(f.longitude - 21.15) < 1e-6 && abs(f.latitude - 42.66) < 1e-4, "${f.latitude}, ${f.longitude}")
        val middle = f.at(f.latitude to f.longitude, density)
        assertTrue(abs(middle.x - 400f) < 0.1f && abs(middle.y - 500f) < 0.1f, "$middle")
    }

    @Test
    fun aRunOnTheSpotIsNotShownThroughAMicroscope() {
        val f = MapFrame.fit(MapBounds(42.66, 21.15, 42.66, 21.15), size, 0.dp, 0.dp, 0.dp, 0.dp)
        assertTrue(f.zoom <= 16.5 + 1e-9 && f.zoom > 16)
    }
}
