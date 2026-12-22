package io.fitplatform.backend.coach

import io.fitplatform.backend.activity.TimedActivity
import io.fitplatform.backend.coach.proposal.GuardInput
import io.fitplatform.backend.coach.proposal.ProposalGuard
import io.fitplatform.backend.coach.proposal.Violation
import io.fitplatform.backend.coach.proposal.WorkoutIntensity
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.ProposedChange
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.TrainingPhase
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class ProposalGuardTest {
    /** A Tuesday. This week is Monday 14 to Sunday 20; a proposal may change days up to Sunday 27. */
    private val today = LocalDate(2026, 12, 15)
    private val zone = TimeZone.of("Europe/Belgrade")
    private fun day(d: Int) = LocalDate(2026, 12, d)

    private val profile = ProfileDto(
        userId = "u1", email = "a@b.c", displayName = "Ada", timezone = zone.id, unitSystem = UnitSystem.METRIC,
        maxHr = 190, version = 1, updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
    )

    /** Four full weeks before this one, each with runs of 40, 40 and 70 minutes: 150 minutes a week, longest 70. */
    private val snapshot = run {
        var id = 0
        val runs = (1..4).flatMap { back ->
            val monday = day(14).minus(7 * back, DateTimeUnit.DAY)
            listOf(1 to 40, 3 to 40, 6 to 70).map { (offset, minutes) ->
                val on = monday.plus(offset, DateTimeUnit.DAY)
                DatedActivity(
                    on,
                    TimedActivity(
                        ActivitySummaryDto(
                            id = "a${id++}", source = ActivitySource.FIT_UPLOAD, sport = Sport.RUNNING, name = "Run",
                            startAt = on.atStartOfDayIn(zone) + 7.hours, elapsedS = minutes * 60.0, distanceM = minutes * 180.0, version = 1,
                        ),
                        timerS = minutes * 60.0,
                    ),
                )
            }
        }
        AthleteSnapshotBuilder.build(
            SnapshotInput(
                today = today, now = Instant.parse("2026-12-15T10:00:00Z"), zone = zone, profile = profile, activities = runs,
                efforts = emptyList(), records = emptyList(), workouts = emptyList(), races = emptyList(), entered = emptyList(), plan = null,
            ),
        )
    }

    private fun steps(vararg steps: WorkoutStep) = WorkoutDefinition(sport = Sport.RUNNING, name = "Run", steps = steps.toList())

    private fun easy(minutes: Int) = steps(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60), StepTarget.HeartRateZone(2)))

    /** 10 minutes easy either side of [minutes] in zone 4. */
    private fun tempo(minutes: Int) = steps(
        WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600), StepTarget.HeartRateZone(2)),
        WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(minutes * 60), StepTarget.HeartRateZone(4)),
        WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(600)),
    )

    private fun w(
        id: String,
        on: LocalDate,
        minutes: Int,
        role: WorkoutRole? = WorkoutRole.EASY,
        status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED,
        kind: ScheduledWorkoutKind = ScheduledWorkoutKind.WORKOUT,
        definition: WorkoutDefinition = if (role == WorkoutRole.THRESHOLD || role == WorkoutRole.INTERVALS) tempo(minutes - 20) else easy(minutes),
    ) = ScheduledWorkoutDto(
        id = id, planId = "p1", scheduledOn = on, kind = kind, role = role, definition = definition,
        estimate = WorkoutEstimate(minutes * 60, null, null, emptySet()), status = status, version = 3,
        updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
    )

    /** Last Sunday's long run, done; this week 175 minutes; next week 180. Rest on Mondays, Fridays and Saturdays. */
    private val calendar = listOf(
        w("l0", day(13), 70, WorkoutRole.LONG, ScheduledWorkoutStatus.COMPLETED),
        w("e1", day(15), 30),
        w("t1", day(16), 45, WorkoutRole.THRESHOLD),
        w("e2", day(17), 30),
        w("l1", day(20), 70, WorkoutRole.LONG),
        w("e4", day(22), 30),
        w("i1", day(23), 45, WorkoutRole.INTERVALS),
        w("e5", day(24), 30),
        w("l2", day(27), 75, WorkoutRole.LONG),
    )

    private fun input(
        workouts: List<ScheduledWorkoutDto> = calendar,
        thisWeek: TrainingPhase = TrainingPhase.BUILD,
        nextWeek: TrainingPhase = TrainingPhase.BUILD,
    ) = GuardInput(today, snapshot, workouts, mapOf(day(14) to thisWeek, day(21) to nextWeek), mapOf("p1" to (day(1)..day(31))))

    private fun answer(vararg changes: ProposedChange, citations: List<String> = listOf("running.weeksWithRunning"), unknowns: List<String> = emptyList()) =
        CoachAnswer("You ran all four weeks; one change for Thursday.", citations, unknowns, changes.toList())

    private fun rules(violations: List<Violation>) = violations.map { it.rule }.toSet()

    @Test
    fun `a change that keeps the rules passes, and so does proposing nothing`() {
        assertEquals(emptyList(), ProposalGuard.check(answer(ProposedChange.Move("e2", day(18), "A day after the tempo.")), input()))
        assertEquals(emptyList(), ProposalGuard.check(answer(), input()))
        assertEquals(LocalDate(2026, 12, 27), ProposalGuard.windowEnd(today))
    }

    @Test
    fun `only planned workouts in the coming days change, each once, and never the race`() {
        val race = w("r1", day(26), 40, WorkoutRole.RACE, kind = ScheduledWorkoutKind.RACE)
        val v = ProposalGuard.check(
            answer(
                ProposedChange.Skip("nope", "Gone."),
                ProposedChange.Move("l0", day(19), "Again."),
                ProposedChange.Move("e1", day(28), "Later."),
                ProposedChange.Move("e4", day(22), "Same."),
                ProposedChange.Skip("r1", "No race."),
                ProposedChange.Skip("e5", "Tired."),
                ProposedChange.Move("e5", day(25), "Tired."),
                ProposedChange.Add(day(18), steps(), "Nothing in it."),
                ProposedChange.Add(day(19), easy(30).copy(sport = Sport.CYCLING), "A ride."),
            ),
            input(calendar + race),
        )
        assertEquals(
            listOf(0 to "UNKNOWN_WORKOUT", 1 to "NOT_PLANNED", 2 to "OUTSIDE_WINDOW", 3 to "SAME_DAY", 4 to "RACE_FIXED", 6 to "TWICE", 7 to "DEFINITION", 8 to "SPORT"),
            v.map { it.change!! to it.rule }.distinct(),
        )
    }

    @Test
    fun `it cites known facts only, and lists as unknown only what is missing`() {
        val v = ProposalGuard.check(
            answer(citations = listOf("running.weeksWithRunning", "body.weightKg", "running.vo2max"), unknowns = listOf("heart.restingHr", "heart.maxHr")),
            input(),
        )
        assertEquals(
            listOf(
                "CITES_MISSING" to "body.weightKg is missing: list it in unknowns rather than citing it.",
                "UNKNOWN_FACT" to "running.vo2max is not a fact in the snapshot.",
                "NOT_MISSING" to "heart.maxHr is not missing from the snapshot.",
            ),
            v.map { it.rule to it.message },
        )
        assertTrue("SUMMARY" in rules(ProposalGuard.check(answer().copy(summary = " "), input())))
    }

    @Test
    fun `a week grows to 10 percent over recent running at most, and not at all in a taper`() {
        // Recent weeks: 150 minutes. This week is planned at 175, already more: it may not grow.
        val limits = ProposalGuard.limits(input())
        assertEquals(listOf(175 * 60, 180 * 60), limits.map { it.plannedSeconds })
        assertEquals(listOf(175 * 60, 180 * 60), limits.map { it.maxSeconds })
        assertEquals(listOf(77 * 60, 77 * 60), limits.map { it.maxSingleRunSeconds }, "the longest recent run, 70 minutes, plus 10 %")

        val extra = answer(ProposedChange.Add(day(18), easy(30), "More."))
        assertEquals(setOf("VOLUME"), rules(ProposalGuard.check(extra, input())))
        // Next week lighter, at 140 minutes: a run 10 minutes longer fits under 165 in a build week, not in a taper.
        val lighter = calendar.filterNot { it.id == "e5" }.map { if (it.id == "e4") w("e4", day(22), 20) else it }
        assertEquals(emptyList(), ProposalGuard.check(answer(ProposedChange.Replace("e4", easy(30), "Back to 30.")), input(lighter)))
        assertEquals(setOf("VOLUME"), rules(ProposalGuard.check(answer(ProposedChange.Replace("e4", easy(30), "Back to 30.")), input(lighter, nextWeek = TrainingPhase.TAPER))))
    }

    @Test
    fun `no run longer than the long run allows, and none longer at all in a recovery week`() {
        val longer = answer(ProposedChange.Replace("l1", easy(90), "Longer."))
        assertTrue("LONG_RUN" in rules(ProposalGuard.check(longer, input())))
        val shorterWeek = calendar.filterNot { it.id == "e1" || it.id == "e2" }
        assertEquals(emptyList(), ProposalGuard.check(answer(ProposedChange.Replace("l1", easy(77), "Longer.")), input(shorterWeek)))
        assertEquals(setOf("LONG_RUN", "VOLUME"), rules(ProposalGuard.check(answer(ProposedChange.Replace("l1", easy(80), "Longer.")), input(shorterWeek, thisWeek = TrainingPhase.RECOVERY))))
    }

    @Test
    fun `hard sessions stay at two a week, none are added in a base week, and never back to back`() {
        // Thursday's easy run as a tempo: right after Wednesday's.
        val tempoThursday = answer(ProposedChange.Replace("e2", tempo(10), "Sharper."))
        assertEquals(setOf("BACK_TO_BACK"), rules(ProposalGuard.check(tempoThursday, input())))

        // Tuesday's instead, with Wednesday's moved to Thursday: two hard days apart, fine in a build week...
        val apart = answer(ProposedChange.Replace("e1", tempo(10), "Sharper."), ProposedChange.Move("t1", day(18), "Spaced."), ProposedChange.Move("e2", day(16), "Spaced."))
        assertEquals(emptyList(), ProposalGuard.check(apart, input()))
        // ...but not in a base week.
        assertEquals(setOf("HARD_SESSIONS"), rules(ProposalGuard.check(apart, input(thisWeek = TrainingPhase.BASE))))

        // A third one.
        val third = answer(ProposedChange.Replace("e1", tempo(10), "Sharper."), ProposedChange.Replace("e2", tempo(10), "Sharper."))
        assertTrue("HARD_SESSIONS" in rules(ProposalGuard.check(third, input())))
    }

    @Test
    fun `a week with a rest day keeps one`() {
        val busy = listOf(
            w("b1", day(21), 20), w("b2", day(22), 20), w("b3", day(23), 20), w("b4", day(23), 20), w("b5", day(24), 20),
            w("b6", day(26), 20), w("b7", day(27), 60, WorkoutRole.LONG),
        )
        assertEquals(setOf("REST_DAY"), rules(ProposalGuard.check(answer(ProposedChange.Move("b4", day(25), "Spread.")), input(busy))))
        assertEquals(emptyList(), ProposalGuard.check(answer(ProposedChange.Skip("b4", "Less.")), input(busy)))
    }

    @Test
    fun `hard means at least 5 minutes at threshold or faster, and unknown counts as hard`() {
        val strides = steps(
            WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.HeartRateZone(2)),
            WorkoutStep.Repeat(6, listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(20), StepTarget.Pace(240)), WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(60)))),
        )
        assertFalse(WorkoutIntensity.isHard(strides, 190, 270))
        assertFalse(WorkoutIntensity.isHard(easy(60), 190, 270))
        assertTrue(WorkoutIntensity.isHard(tempo(20), 190, 270))
        assertFalse(WorkoutIntensity.isHard(tempo(4), 190, 270))
        val paced = steps(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(3000), StepTarget.Pace(280)))
        assertTrue(WorkoutIntensity.isHard(paced, 190, 270), "within 15 s of threshold, for 14 minutes")
        assertFalse(WorkoutIntensity.isHard(paced, 190, 250))
        assertTrue(WorkoutIntensity.isHard(paced, 190, null), "without a threshold pace, a pace target can't be told easy")
        val hr = steps(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1200), StepTarget.HeartRate(140, 150)))
        assertFalse(WorkoutIntensity.isHard(hr, 190, null))
        assertTrue(WorkoutIntensity.isHard(hr, null, null))
    }
}
