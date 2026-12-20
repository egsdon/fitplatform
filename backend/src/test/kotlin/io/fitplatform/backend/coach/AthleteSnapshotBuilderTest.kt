package io.fitplatform.backend.coach

import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.training.engine.RunningFitness
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.EffortType
import io.fitplatform.contracts.api.activity.MetricSource
import io.fitplatform.contracts.api.activity.SourcedValue
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.SnapshotFact
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.junit.jupiter.api.Test
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class AthleteSnapshotBuilderTest {
    /** A Tuesday: this week began on Monday the 14th. */
    private val today = LocalDate(2026, 12, 15)
    private val zone = TimeZone.of("Europe/Belgrade")

    private val profile = ProfileDto(
        userId = "u1", email = "a@b.c", displayName = "Ada", timezone = zone.id, unitSystem = UnitSystem.METRIC,
        version = 1, updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
    )

    private var nextId = 1

    private fun run(
        on: LocalDate,
        seconds: Double? = 1800.0,
        meters: Double? = 6000.0,
        avgHr: Int? = null,
        load: Double? = null,
        sport: Sport = Sport.RUNNING,
    ) = DatedActivity(
        on,
        TimedActivity(
            ActivitySummaryDto(
                id = "a${nextId++}", source = ActivitySource.FIT_UPLOAD, sport = sport, name = "Run",
                startAt = on.atStartOfDayIn(zone) + 7.hours, elapsedS = seconds?.plus(30), distanceM = meters, avgHr = avgHr,
                trainingLoad = load?.let { SourcedValue(it, MetricSource.CALCULATED, "edwards-trimp") }, version = 1,
            ),
            timerS = seconds,
        ),
    )

    private fun input(
        profile: ProfileDto = this.profile,
        activities: List<DatedActivity> = emptyList(),
        efforts: List<EffortInput> = emptyList(),
        workouts: List<ScheduledWorkoutDto> = emptyList(),
        races: List<RaceDone> = emptyList(),
        entered: List<EnteredResult> = emptyList(),
        garminVo2max: Pair<LocalDate, Double>? = null,
    ) = SnapshotInput(
        today = today, now = Instant.parse("2026-12-15T10:00:00Z"), zone = zone, profile = profile, activities = activities,
        efforts = efforts, records = emptyList(), workouts = workouts, races = races, entered = entered, plan = null,
        garminVo2max = garminVo2max,
    )

    private fun build(input: SnapshotInput): AthleteSnapshotDto = AthleteSnapshotBuilder.build(input)

    private fun assertMissing(fact: SnapshotFact) {
        assertEquals(Provenance.MISSING, fact.provenance)
        assertNull(fact.value, "a missing fact has no value")
        assertTrue(!fact.note.isNullOrBlank(), "a missing fact says why")
    }

    @Test
    fun `with nothing known, every fact says it's missing and none is filled in`() {
        val s = build(input())

        listOf(
            s.body.ageYears, s.body.weightKg, s.body.heightCm, s.heart.maxHr, s.heart.restingHr, s.heart.zonesSource,
            s.heart.lactateThresholdHr, s.running.longestRunSeconds, s.running.longestRunMeters, s.running.zone2PaceSecondsPerKm,
            s.running.vo2maxDevice, s.running.vo2maxEstimate, s.running.thresholdPaceSecondsPerKm, s.load.fitness, s.load.form,
            s.compliance.completedShare,
        ).forEach(::assertMissing)
        assertTrue(s.heart.zones.isEmpty())
        s.load.weekly.forEach(::assertMissing)

        // No runs recorded is a measurement (zero), but it has no pace, and that is not listed as missing.
        assertEquals(8, s.running.weeks.size)
        assertEquals(LocalDate(2026, 10, 26), s.running.weeks.first().startsOn)
        assertEquals(LocalDate(2026, 12, 14), s.running.weeks.last().startsOn)
        s.running.weeks.forEach {
            assertEquals(SnapshotFact(0.0, Provenance.MEASURED), it.runs)
            assertEquals(SnapshotFact(0.0, Provenance.MEASURED), it.meters)
            assertMissing(it.paceSecondsPerKm)
        }
        assertEquals(0.0, s.running.weeksWithRunning.value)

        val paths = s.missing.map { it.path }
        assertTrue("heart.maxHr" in paths && "running.vo2maxEstimate" in paths && "load.weekly[3]" in paths, paths.toString())
        assertTrue(paths.none { it.startsWith("running.weeks") }, paths.toString())
        assertTrue(s.missing.all { it.reason.isNotBlank() })
    }

    @Test
    fun `profile values keep their source, and zones come from max heart rate`() {
        val s = build(
            input(
                profile.copy(
                    maxHr = 190, maxHrSource = ValueSource.MEASURED, restingHr = 48, restingHrSource = ValueSource.USER_ENTERED,
                    birthDate = LocalDate(1990, 12, 16), weightKg = 61.25, sex = Sex.FEMALE,
                ),
            ),
        )
        assertEquals(SnapshotFact(190.0, Provenance.MEASURED), s.heart.maxHr)
        assertEquals(SnapshotFact(48.0, Provenance.USER_ENTERED), s.heart.restingHr)
        assertEquals(35.0, s.body.ageYears.value, "turns 36 tomorrow")
        assertEquals(Provenance.CALCULATED, s.body.ageYears.provenance)
        assertEquals(SnapshotFact(61.3, Provenance.USER_ENTERED), s.body.weightKg)
        assertEquals(Sex.FEMALE, s.body.sex)
        assertEquals(HeartRateZoneDto(2, 114, 133), s.heart.zones[1])
        assertEquals(HeartRateZoneDto(5, 171, 190), s.heart.zones[4])
        assertEquals(Provenance.CALCULATED, s.heart.zonesSource.provenance)
        // Still unknown without Garmin.
        assertMissing(s.heart.lactateThresholdHr)
        assertTrue(s.missing.none { it.path == "heart.maxHr" })
    }

    @Test
    fun `weeks of running are measured sums, and what is missing from a run is said`() {
        val lastWeek = LocalDate(2026, 12, 7)
        val s = build(
            input(
                activities = listOf(
                    run(lastWeek, 1800.0, 6000.0),
                    run(lastWeek.plus(2, DateTimeUnit.DAY), 3600.0, 12000.0),
                    run(lastWeek.plus(4, DateTimeUnit.DAY), 1200.0, null), // treadmill without distance
                    run(lastWeek.plus(5, DateTimeUnit.DAY), sport = Sport.CYCLING), // not running
                    run(today, 2400.0, 8000.0),
                    run(LocalDate(2026, 10, 27), 1500.0, 5000.0), // the oldest week
                ),
            ),
        )
        val week = s.running.weeks[6]
        assertEquals(lastWeek, week.startsOn)
        assertEquals(3.0, week.runs.value)
        assertEquals(3, week.runs.activityIds.size)
        assertEquals(6600.0, week.seconds.value)
        assertEquals(18000.0, week.meters.value)
        assertEquals("1 run has no distance, left out.", week.meters.note)
        // Pace from the runs with both: 5400 s over 18 km.
        assertEquals(SnapshotFact(300.0, Provenance.CALCULATED, "time-over-distance"), week.paceSecondsPerKm)

        assertEquals(1.0, s.running.weeks.last().runs.value, "this week so far")
        // Full weeks only: the oldest and last week.
        assertEquals(2.0, s.running.weeksWithRunning.value)
        assertEquals((4.0 / 7 * 10).roundToInt() / 10.0, s.running.runsPerWeek.value)
        // Longest in the last 4 weeks, by time and by distance.
        assertEquals(3600.0, s.running.longestRunSeconds.value)
        assertEquals(12000.0, s.running.longestRunMeters.value)
        assertEquals(Provenance.MEASURED, s.running.longestRunMeters.provenance)
    }

    @Test
    fun `zone-2 pace compares the last 4 weeks with the 4 before`() {
        val p = profile.copy(maxHr = 200, maxHrSource = ValueSource.USER_ENTERED)
        val s = build(
            input(
                p,
                activities = listOf(
                    run(today.minus(3, DateTimeUnit.DAY), 1800.0, 6000.0, avgHr = 130), // zone 2 (120-140)
                    run(today.minus(5, DateTimeUnit.DAY), 1800.0, 6000.0, avgHr = 150), // zone 3: left out
                    run(today.minus(40, DateTimeUnit.DAY), 1950.0, 6000.0, avgHr = 125),
                ),
            ),
        )
        assertEquals(300.0, s.running.zone2PaceSecondsPerKm.value)
        assertEquals(1, s.running.zone2PaceSecondsPerKm.activityIds.size)
        assertEquals(325.0, s.running.zone2PacePreviousSecondsPerKm.value)

        // Without max heart rate it can't be told.
        assertMissing(build(input(activities = listOf(run(today, avgHr = 130)))).running.zone2PaceSecondsPerKm)
    }

    @Test
    fun `fitness comes from the best recent effort, race or entered result`() {
        val fiveK = EffortInput(EffortType.KM_5, 1200.0, "run-5k", today.minus(10, DateTimeUnit.DAY))
        val slowTen = EffortInput(EffortType.KM_10, 3000.0, "run-10k", today.minus(20, DateTimeUnit.DAY))
        val oldFast = EffortInput(EffortType.KM_5, 1000.0, "old", today.minus(100, DateTimeUnit.DAY))
        val oneKm = EffortInput(EffortType.KM_1, 150.0, "km", today.minus(1, DateTimeUnit.DAY)) // too short for the equations

        val s = build(input(efforts = listOf(slowTen, fiveK, oldFast, oneKm)))
        val expected = RunningFitness.fromPerformance(5000.0, 1200.0)!!
        assertEquals((expected.vo2max * 10).roundToInt() / 10.0, s.running.vo2maxEstimate.value)
        assertEquals(Provenance.CALCULATED, s.running.vo2maxEstimate.provenance)
        assertEquals(RunningFitness.METHOD, s.running.vo2maxEstimate.method)
        assertEquals(listOf("run-5k"), s.running.vo2maxEstimate.activityIds)
        assertEquals("From your fastest 5 km in a run, on 2026-12-05.", s.running.vo2maxEstimate.note)
        assertEquals(expected.thresholdSecondsPerKm.toDouble(), s.running.thresholdPaceSecondsPerKm.value)
        assertMissing(s.running.vo2maxDevice)

        // Garmin's own stands beside it, as Garmin's.
        val garmin = build(input(garminVo2max = LocalDate(2026, 12, 13) to 51.4)).running.vo2maxDevice
        assertEquals(51.4, garmin.value)
        assertEquals("garmin", garmin.method)
        assertEquals("Garmin's own figure, of 2026-12-13.", garmin.note)

        // A result entered for a plan counts too, and says so.
        val entered = build(input(efforts = listOf(slowTen), entered = listOf(EnteredResult(today.minus(7, DateTimeUnit.DAY), 21097, 5400))))
        assertTrue(entered.running.vo2maxEstimate.note!!.startsWith("From a result you entered"))
        assertTrue(entered.running.vo2maxEstimate.activityIds.isEmpty())

        // Only old efforts: missing.
        assertMissing(build(input(efforts = listOf(oldFast))).running.vo2maxEstimate)
    }

    @Test
    fun `load averages daily load over 42 and 7 days, and says what it leaves out`() {
        val days = (0 until AthleteSnapshotBuilder.LOAD_DAYS).map { today.minus(it, DateTimeUnit.DAY) }
        val s = build(input(activities = days.map { run(it, load = 100.0) } + run(today, load = null)))

        val fitness = 100 * (1 - (41.0 / 42).pow(90))
        val fatigue = 100 * (1 - (6.0 / 7).pow(90))
        assertEquals((fitness * 10).roundToInt() / 10.0, s.load.fitness.value)
        assertEquals((fatigue * 10).roundToInt() / 10.0, s.load.fatigue.value)
        assertEquals(((fitness - fatigue) * 10).roundToInt() / 10.0, s.load.form.value)
        assertEquals("exponential-average-42d-7d", s.load.fitness.method)
        assertEquals("1 of 43 activities in the last 6 weeks have no load (no heart rate or no max heart rate) and count as 0.", s.load.fitness.note)
        // This week so far: Monday and Tuesday. The weeks before: 7 days each.
        assertEquals(listOf(700.0, 700.0, 700.0, 200.0), s.load.weekly.map { it.value })

        val short = build(input(activities = listOf(run(today, load = 80.0))))
        assertTrue(short.load.fitness.note!!.contains("still building up"))
    }

    @Test
    fun `compliance counts the last 4 weeks, and races done are measured results`() {
        fun workout(on: LocalDate, status: ScheduledWorkoutStatus, kind: ScheduledWorkoutKind = ScheduledWorkoutKind.WORKOUT, activity: String? = null) =
            ScheduledWorkoutDto(
                id = "w${nextId++}", scheduledOn = on, kind = kind,
                definition = WorkoutDefinition(sport = Sport.RUNNING, name = "Run", steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800)))),
                estimate = WorkoutEstimate(null, null, null, emptySet()), status = status, completedActivityId = activity, version = 1,
                updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
            )
        val workouts = listOf(
            workout(today.minus(1, DateTimeUnit.DAY), ScheduledWorkoutStatus.COMPLETED),
            workout(today.minus(2, DateTimeUnit.DAY), ScheduledWorkoutStatus.PLANNED),
            workout(today.minus(3, DateTimeUnit.DAY), ScheduledWorkoutStatus.SKIPPED),
            workout(today.minus(4, DateTimeUnit.DAY), ScheduledWorkoutStatus.COMPLETED),
            workout(today.minus(40, DateTimeUnit.DAY), ScheduledWorkoutStatus.PLANNED), // before the 4 weeks
        )
        val race = run(LocalDate(2026, 11, 1), 5400.0, 21200.0)
        val s = build(
            input(
                workouts = workouts,
                races = listOf(RaceDone(race.date, race.activity)),
                entered = listOf(EnteredResult(LocalDate(2026, 11, 20), 10000, 2700), EnteredResult(LocalDate(2026, 10, 1), 10000, 2700)),
            ),
        )
        with(s.compliance) {
            assertEquals(LocalDate(2026, 11, 17), from)
            assertEquals(LocalDate(2026, 12, 14), to)
            assertEquals(4, planned)
            assertEquals(2, completed)
            assertEquals(1, skipped)
            assertEquals(1, missed)
            assertEquals(SnapshotFact(0.5, Provenance.CALCULATED, "completed-over-planned"), completedShare)
        }
        // Newest first; the same entered result once.
        assertEquals(listOf(LocalDate(2026, 11, 20), LocalDate(2026, 11, 1)), s.results.map { it.on })
        assertEquals(Provenance.USER_ENTERED, s.results[0].seconds.provenance)
        assertEquals(SnapshotFact(5430.0, Provenance.MEASURED, activityIds = listOf(race.activity.summary.id)), s.results[1].seconds)
    }
}
