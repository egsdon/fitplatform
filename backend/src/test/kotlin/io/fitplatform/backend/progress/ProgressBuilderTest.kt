package io.fitplatform.backend.progress

import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.coach.DatedActivity
import io.fitplatform.backend.coach.EffortInput
import io.fitplatform.backend.integration.garmin.GarminVo2max
import io.fitplatform.backend.training.engine.RunningFitness
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.SourcedValue
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.progress.ConsistencyDto
import io.fitplatform.contracts.api.progress.ProgressWeekDto
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import org.junit.jupiter.api.Test

class ProgressBuilderTest {
    /** A Tuesday: this week began on Monday the 14th. */
    private val today = LocalDate(2026, 12, 15)
    private val monday = LocalDate(2026, 12, 14)
    private val zone = TimeZone.of("Europe/Belgrade")
    private var nextId = 1

    private fun run(on: LocalDate, seconds: Double? = 1800.0, meters: Double? = 6000.0, load: Double? = null, sport: Sport = Sport.RUNNING) = DatedActivity(
        on,
        TimedActivity(
            ActivitySummaryDto(
                id = "a${nextId++}", source = ActivitySource.FIT_UPLOAD, sport = sport, name = "Run",
                startAt = on.atStartOfDayIn(zone) + 7.hours, elapsedS = seconds?.plus(30), distanceM = meters,
                trainingLoad = load?.let { SourcedValue(it, MetricSource.CALCULATED, "edwards-trimp") }, version = 1,
            ),
            timerS = seconds,
        ),
    )

    private fun weeksAgo(n: Int, day: Int = 2) = monday.minus(7 * n - (day - 1), DateTimeUnit.DAY)

    private fun build(activities: List<DatedActivity> = emptyList(), efforts: List<EffortInput> = emptyList()) =
        ProgressBuilder.build(ProgressInput(today, 12, activities, efforts, emptyList(), emptyList(), emptyList()))

    @Test
    fun `nothing recorded gives empty weeks and says why the rest is missing`() {
        val p = build()
        assertEquals(12, p.weeks.size)
        assertEquals(LocalDate(2026, 9, 28), p.weeks.first().startsOn)
        assertEquals(monday, p.weeks.last().startsOn)
        assertTrue(p.weeks.all { it.runs == 0 && it.seconds == 0.0 && it.paceSecondsPerKm == null && it.load == null })
        assertEquals(ConsistencyDto(0, 11, 0, 0), p.consistency)
        assertTrue(p.load.isEmpty() && p.vo2max.isEmpty() && p.predictions.isEmpty())
        assertEquals(setOf("load", "vo2max", "predictions"), p.notes.keys)
    }

    @Test
    fun `weeks sum what runs recorded, leave out what they lack, and count load from every sport`() {
        val p = build(
            listOf(
                run(weeksAgo(1), 1800.0, 6000.0, load = 40.0),
                run(weeksAgo(1, day = 4), 3600.0, 10_000.0, load = 60.0),
                run(weeksAgo(1, day = 6), null, 5000.0),
                run(weeksAgo(1, day = 7), 3600.0, null, load = 20.0, sport = Sport.CYCLING),
                run(today, 1500.0, 5000.0),
            ),
        )
        val last = p.weeks[10]
        assertEquals(ProgressWeekDto(weeksAgo(1, day = 1), runs = 3, seconds = 5400.0, meters = 21_000.0, paceSecondsPerKm = 338.0, incomplete = 1, load = 120.0), last)
        assertEquals(1, p.weeks[11].runs)
        assertNull(p.weeks[11].load, "no activity this week has a load")
        assertTrue("1 run has no time or no distance" in p.notes.getValue("weeks"))
    }

    @Test
    fun `streaks count weeks with running up to last week, and this week once it has a run`() {
        fun weeks(vararg ran: Boolean) = ran.mapIndexed { i, r -> ProgressWeekDto(monday.minus(7 * (ran.size - 1 - i), DateTimeUnit.DAY), if (r) 1 else 0, 0.0, 0.0) }
        assertEquals(ConsistencyDto(4, 5, 2, 2), ProgressBuilder.consistency(weeks(true, true, false, true, true, false)))
        assertEquals(ConsistencyDto(3, 5, 3, 3), ProgressBuilder.consistency(weeks(true, false, false, true, true, true)))
        assertEquals(ConsistencyDto(4, 5, 0, 4), ProgressBuilder.consistency(weeks(true, true, true, true, false, false)))
    }

    @Test
    fun `load builds up from the weeks before, and fitness, fatigue and form follow it`() {
        val p = build((0 until 140).map { run(today.minus(it, DateTimeUnit.DAY), load = 50.0) })
        assertEquals(LocalDate(2026, 9, 28), p.load.first().date)
        assertEquals(today, p.load.last().date)
        val end = p.load.last()
        // Daily load of 50 for 140 days: fatigue (7 days) is all but there, fitness (42 days) not quite.
        assertEquals(50.0, end.fatigue)
        assertTrue(end.fitness in 45.0..50.0, "fitness ${end.fitness}")
        assertEquals((end.fitness - end.fatigue) * 10, (end.form * 10).roundToInt().toDouble(), 1.0)
        assertNull(p.notes["load"])
    }

    @Test
    fun `the VO2max estimate follows the best effort of the 12 weeks before each week, and predicts races from today's`() {
        val fast = EffortInput(EffortType.KM_5, 24 * 60.0, "a1", weeksAgo(8))
        val faster = EffortInput(EffortType.KM_5, 22 * 60.0, "a2", weeksAgo(2))
        val p = build(efforts = listOf(fast, faster))
        val vo2 = { seconds: Double -> (RunningFitness.fromPerformance(5000.0, seconds)!!.vo2max * 10).roundToInt() / 10.0 }
        assertEquals(weeksAgo(8, day = 1), p.vo2max.first().weekOf, "no point before the first effort")
        assertEquals(vo2(24 * 60.0), p.vo2max.first().vo2max)
        assertEquals(vo2(22 * 60.0), p.vo2max.last().vo2max)
        assertEquals(listOf(5_000.0, 10_000.0, 21_097.5, 42_195.0), p.predictions.map { it.distanceMeters })
        assertEquals(22 * 60, p.predictions.first().seconds, 2)
        assertTrue(p.predictionSource!!.startsWith("From your fastest 5 km"))
        assertNull(p.notes["predictions"])
    }

    private fun assertEquals(expected: Int, actual: Int, tolerance: Int) = assertTrue(kotlin.math.abs(expected - actual) <= tolerance, "$actual is not $expected ± $tolerance")

    @Test
    fun `Garmin's VO2max stands until the next one, for 12 weeks, beside this app's estimate`() {
        fun garmin(vararg values: Pair<LocalDate, Double>) =
            ProgressBuilder.build(ProgressInput(today, 12, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), values.map { (on, v) -> GarminVo2max(on.toJavaLocalDate(), v.toInt(), v) })).garminVo2max
        assertNull(garmin())

        val mine = assertNotNull(garmin(weeksAgo(9) to 48.0, weeksAgo(3) to 49.5, monday to 50.2))
        assertEquals(50, mine.value)
        assertEquals(50.2, mine.precise)
        assertEquals(monday, mine.on)
        assertEquals(10, mine.weeks.size, "none in the first two weeks")
        assertEquals(listOf(48.0, 48.0, 48.0, 48.0, 48.0, 48.0, 49.5, 49.5, 49.5, 50.2), mine.weeks.map { it.vo2max })
        assertEquals(monday, mine.weeks.last().weekOf)

        assertNull(garmin(today.minus(84, DateTimeUnit.DAY) to 50.0), "too old to say anything about now")
        assertNotNull(garmin(today.minus(83, DateTimeUnit.DAY) to 50.0))
        assertNull(garmin(today.plus(1, DateTimeUnit.DAY) to 50.0), "not yet")
    }
}
