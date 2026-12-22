package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.training.advice.PlanAdvisor
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.CalendarDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanLengthDto
import io.fitplatform.contracts.api.plan.PlanLengthReason
import io.fitplatform.contracts.api.plan.PlanListDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.RecentResultDto
import io.fitplatform.contracts.api.plan.RunningZonesDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.SetPlanStrengthRequest
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.todayIn
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import java.time.ZoneOffset
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class PlanApiTest : IntegrationTest() {

    @Autowired
    private lateinit var jdbc: JdbcClient

    /** The test users' time zone (see [register]). */
    private val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))

    private val general = CreatePlanDraftRequest(
        goal = TrainingGoal.GENERAL_FITNESS,
        weeks = 6,
        runDaysPerWeek = 4,
        restDays = listOf(1, 5),
        currentWeeklySeconds = 3 * 3600,
        longestRecentRunSeconds = 75 * 60,
    )

    private val half = CreatePlanDraftRequest(
        goal = TrainingGoal.HALF_MARATHON,
        raceDate = today.plus(70, DateTimeUnit.DAY),
        targetTimeSeconds = 6300,
        runDaysPerWeek = 4,
        restDays = listOf(1, 5),
        currentWeeklySeconds = 3 * 3600,
        longestRecentRunSeconds = 75 * 60,
        paces = PlanPacesDto(easySecondsPerKm = 330, tempoSecondsPerKm = 275, intervalSecondsPerKm = 255),
    )

    @Test
    fun `a plan aims at the paces you chose and predicts nothing`() {
        val token = register().accessToken
        val draft = draft(token, half)
        assertEquals(half.paces, draft.inputs.paces)
        assertNull(draft.inputs.recentResult)
        assertNull(draft.inputs.vo2max)
        assertEquals(330, draft.inputs.zonePacesSecondsPerKm[2])
        fun singles(steps: List<WorkoutStep>): List<WorkoutStep.Single> = steps.flatMap { if (it is WorkoutStep.Repeat) singles(it.steps) else listOf(it as WorkoutStep.Single) }
        val targets = draft.weeks.flatMap { it.workouts }.flatMap { singles(it.definition.steps) }.map { it.target }.toSet()
        assertTrue(StepTarget.Pace(330, 15) in targets, "easy running at the easy pace: $targets")
        assertTrue(StepTarget.Pace(275, 5) in targets, "tempo at the tempo pace: $targets")
        assertTrue(targets.none { it is StepTarget.HeartRateZone }, "no heart-rate zones once paces are chosen: $targets")
        // Race pace is the target time's, and nothing is predicted from the paces.
        assertEquals((6300 / 21.097).roundToInt(), draft.summary.goalPaceSecondsPerKm)
        assertTrue(draft.warnings.none { it.code == "NO_PACES" }, "${draft.warnings}")

        val older = draft(token, half.copy(paces = null, recentResult = RecentResultDto(10_000, 48 * 60)))
        assertNotNull(older.inputs.recentResult, "older apps still send a result")
        assertNull(older.inputs.paces)
        val none = draft(token, half.copy(paces = null, targetTimeSeconds = null))
        assertNull(none.summary.goalPaceSecondsPerKm, "no target, no race pace")
        assertTrue(none.warnings.any { it.code == "NO_PACES" })
    }

    @Test
    fun `a draft measures what you leave out and stays off the calendar until approved`() {
        val token = register().accessToken
        // Three runs in the last four weeks, in the user's local morning.
        val ids = listOf(3, 10, 17).map { daysAgo ->
            val start = today.minus(daysAgo, DateTimeUnit.DAY).toJavaLocalDate().atTime(6, 30).toInstant(ZoneOffset.UTC)
            importFit(token, FitFixtures.activity(FitFixtures.Spec(start = start)))
        }
        val timer = ids.map { perform(get(ApiPaths.activity(it), token)).decode<ActivityDetailDto>().timerS!! }

        val draft = draft(token, general.copy(currentWeeklySeconds = null, longestRecentRunSeconds = null))
        assertEquals(PlanStatus.DRAFT, draft.summary.status)
        assertEquals((timer.sum() / 4).roundToInt(), draft.inputs.currentWeeklySeconds)
        assertEquals(timer.max().roundToInt(), draft.inputs.longestRecentRunSeconds)
        assertEquals(InputSource.ACTIVITIES, draft.inputs.currentWeeklySource)
        assertEquals(InputSource.ACTIVITIES, draft.inputs.longestRecentRunSource)
        assertEquals(InputSource.ENTERED, draft.inputs.restDaysSource)
        assertTrue(draft.warnings.any { it.code == "LOW_START" }, "under 90 minutes a week: ${draft.warnings}")
        assertEquals(today, draft.summary.startDate)

        // Every calendar week from the first Monday to the last day, the workouts inside them.
        val weeks = draft.weeks
        assertEquals(monday(today), weeks.first().startsOn)
        assertTrue(weeks.all { it.phase != null && it.index != null })
        assertTrue(weeks.flatMap { it.workouts }.all { it.scheduledOn >= today && it.scheduledOn <= draft.summary.endDate })
        assertTrue(weeks.flatMap { it.workouts }.none { it.scheduledOn.dayOfWeek.isoDayNumber in setOf(1, 5) }, "rest days respected")

        val to = today.plus(13, DateTimeUnit.DAY)
        val before = calendar(token, today, to)
        assertTrue(before.weeks.flatMap { it.days }.all { it.workouts.isEmpty() && !it.restDay }, "a draft is not on the calendar")
        assertNull(before.currentPlan)

        val active = approve(token, draft.summary.id)
        assertEquals(PlanStatus.ACTIVE, active.summary.status)
        assertNotNull(active.summary.approvedAt)
        val after = calendar(token, today, to)
        assertEquals(draft.summary.id, after.currentPlan?.id)
        val days = after.weeks.flatMap { it.days }
        val planned = days.flatMap { it.workouts }
        // Whole weeks: up to the Sunday after `to`.
        assertEquals(draft.weeks.flatMap { it.workouts }.filter { it.scheduledOn <= after.to }.map { it.id }, planned.map { it.id })
        days.forEach { day ->
            val inPlan = day.date >= today && day.date <= active.summary.endDate
            assertEquals(inPlan && day.workouts.isEmpty(), day.restDay, "rest day on ${day.date}")
        }
        val firstWeek = after.weeks.first()
        assertEquals(draft.summary.id, firstWeek.planId)
        assertEquals(firstWeek.days.flatMap { it.workouts }.sumOf { it.estimate.durationSeconds!! }, firstWeek.planned.seconds)
    }

    @Test
    fun `the calendar puts activities on their own local day and adds up the running`() {
        val token = register().accessToken
        // 23:30 UTC at UTC+1 is 00:30 the next day where it was run.
        val day = today.minus(5, DateTimeUnit.DAY)
        val late = day.minus(1, DateTimeUnit.DAY).toJavaLocalDate().atTime(23, 30).toInstant(ZoneOffset.UTC)
        val run = importFit(token, FitFixtures.activity(FitFixtures.Spec(start = late, utcOffsetS = 3600)))
        val ride = importFit(
            token,
            FitFixtures.activity(FitFixtures.Spec(start = late.plusSeconds(4 * 3600), sport = com.garmin.fit.Sport.CYCLING)),
        )

        val cal = calendar(token, day, day)
        assertEquals(monday(day), cal.from)
        assertEquals(monday(day).plus(6, DateTimeUnit.DAY), cal.to)
        val week = cal.weeks.single()
        assertEquals(listOf(run, ride), week.days.single { it.date == day }.activities.map { it.id })
        val detail = perform(get(ApiPaths.activity(run), token)).decode<ActivityDetailDto>()
        assertEquals(detail.timerS!!.roundToInt(), week.actual.seconds, "running only: the ride does not count")
        assertEquals(detail.summary.distanceM!!.roundToInt(), week.actual.meters)
        assertTrue(week.actual.complete)
        assertEquals(0, week.planned.seconds)
    }

    @Test
    fun `one current plan at a time, and approving clears the other drafts`() {
        val token = register().accessToken
        val first = draft(token, general)
        val second = draft(token, half)
        assertEquals(setOf(second.summary.id, first.summary.id), plans(token).items.map { it.id }.toSet())

        approve(token, second.summary.id)
        assertEquals(ErrorCodes.NOT_FOUND, perform(get(ApiPaths.plan(first.summary.id), token)).problem(404).code)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.planApprove(second.summary.id), token)).problem(409).code)

        val third = draft(token, general)
        assertEquals(ErrorCodes.PLAN_ALREADY_ACTIVE, perform(postAction(ApiPaths.planApprove(third.summary.id), token)).problem(409).code)

        // Once the plan has ended it no longer blocks a new one: it reads as completed straight away. It started
        // earlier too: a plan drafted on a Monday starts that day, after yesterday's end.
        jdbc.sql("update training_plan set end_date = :d, start_date = least(start_date, :d) where id = :id")
            .param("d", today.minus(1, DateTimeUnit.DAY).toJavaLocalDate()).param("id", UUID.fromString(second.summary.id)).update()
        assertEquals(PlanStatus.COMPLETED, perform(get(ApiPaths.plan(second.summary.id), token)).decode<PlanDto>().summary.status)
        assertEquals(third.summary.id, approve(token, third.summary.id).summary.id)
        assertEquals(PlanStatus.COMPLETED, plans(token).items.single { it.id == second.summary.id }.status)

        // Plans are private.
        val other = register().accessToken
        assertEquals(404, perform(get(ApiPaths.plan(third.summary.id), other)).response.status)
        assertEquals(404, perform(postAction(ApiPaths.planPause(third.summary.id), other)).response.status)
    }

    @Test
    fun `workouts move, change, skip and go, within the rules`() {
        val token = register().accessToken
        val plan = approve(token, draft(token, half).summary.id)
        val workouts = plan.weeks.flatMap { it.workouts }
        val race = workouts.single { it.kind == ScheduledWorkoutKind.RACE }
        assertEquals(half.raceDate, race.scheduledOn)
        // An easy run with a free day after it.
        val taken = workouts.map { it.scheduledOn }.toSet()
        val easy = workouts.first { it.role == WorkoutRole.EASY && it.scheduledOn >= today && it.scheduledOn.plus(1, DateTimeUnit.DAY) !in taken }
        val newDay = easy.scheduledOn.plus(1, DateTimeUnit.DAY)

        val read = perform(get(ApiPaths.scheduledWorkout(easy.id), token))
        assertEquals("\"${easy.version}\"", read.response.getHeader("ETag"))

        val move = UpdateScheduledWorkoutRequest(scheduledOn = newDay)
        assertEquals(ErrorCodes.PRECONDITION_REQUIRED, perform(patch(ApiPaths.scheduledWorkout(easy.id), move, token)).problem(428).code)
        assertEquals(
            ErrorCodes.VERSION_CONFLICT,
            perform(patch(ApiPaths.scheduledWorkout(easy.id), move, token).header("If-Match", "\"${easy.version + 1}\"")).problem(412).code,
        )
        val moved = updated(token, easy, move)
        assertEquals(newDay, moved.scheduledOn)
        assertEquals(easy.version + 1, moved.version)
        assertEquals(listOf(easy.id), calendar(token, newDay, newDay).weeks.single().days.single { it.date == newDay }.workouts.map { it.id })

        fun fieldCodes(req: UpdateScheduledWorkoutRequest) =
            perform(patch(ApiPaths.scheduledWorkout(easy.id), req, token).header("If-Match", "\"${moved.version}\"")).problem(400)
                .fieldErrors.map { "${it.field}:${it.code}" }
        assertEquals(listOf("scheduledOn:IN_PAST"), fieldCodes(UpdateScheduledWorkoutRequest(scheduledOn = today.minus(1, DateTimeUnit.DAY))))
        assertEquals(listOf("scheduledOn:OUTSIDE_PLAN"), fieldCodes(UpdateScheduledWorkoutRequest(scheduledOn = race.scheduledOn.plus(1, DateTimeUnit.DAY))))
        val bad = moved.definition.copy(steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(0))))
        assertEquals(listOf("definition.steps[0].duration.seconds:OUT_OF_RANGE"), fieldCodes(UpdateScheduledWorkoutRequest(definition = bad)))

        // A new definition gets a new estimate.
        val longer = moved.definition.copy(steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(3600), StepTarget.HeartRateZone(2))))
        val changed = updated(token, moved, UpdateScheduledWorkoutRequest(definition = longer))
        assertEquals(3600, changed.estimate.durationSeconds)
        assertEquals(longer, changed.definition)

        val raceMove = UpdateScheduledWorkoutRequest(scheduledOn = race.scheduledOn.minus(1, DateTimeUnit.DAY))
        assertEquals(
            ErrorCodes.INVALID_STATE,
            perform(patch(ApiPaths.scheduledWorkout(race.id), raceMove, token).header("If-Match", "${race.version}")).problem(409).code,
        )

        val skipped = perform(postAction(ApiPaths.scheduledWorkoutSkip(easy.id), token)).decode<ScheduledWorkoutDto>()
        assertEquals(ScheduledWorkoutStatus.SKIPPED, skipped.status)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.scheduledWorkoutSkip(easy.id), token)).problem(409).code)
        assertEquals(
            ErrorCodes.INVALID_STATE,
            perform(patch(ApiPaths.scheduledWorkout(easy.id), move, token).header("If-Match", "${skipped.version}")).problem(409).code,
        )
        val week = calendar(token, newDay, newDay).weeks.single()
        assertEquals(week.days.flatMap { it.workouts }.filter { it.status != ScheduledWorkoutStatus.SKIPPED }.sumOf { it.estimate.durationSeconds!! }, week.planned.seconds)
        assertEquals(ScheduledWorkoutStatus.PLANNED, perform(postAction(ApiPaths.scheduledWorkoutUnskip(easy.id), token)).decode<ScheduledWorkoutDto>().status)

        assertEquals(ErrorCodes.INVALID_STATE, perform(delete(ApiPaths.scheduledWorkout(race.id), token)).problem(409).code)
        assertEquals(204, perform(delete(ApiPaths.scheduledWorkout(easy.id), token)).response.status)
        assertEquals(404, perform(get(ApiPaths.scheduledWorkout(easy.id), token)).response.status)

        // A workout of your own, estimated with the plan's paces.
        val own = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "Hills",
            steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800), StepTarget.HeartRateZone(3))),
        )
        val created = perform(post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, own), token))
        assertEquals(201, created.response.status, created.response.contentAsString)
        val mine = created.decode<ScheduledWorkoutDto>()
        assertNull(mine.planId)
        assertEquals(1800, mine.estimate.durationSeconds)
        assertNotNull(mine.estimate.distanceMeters, "the plan's zone paces turn time into distance")
        assertTrue(mine.id in calendar(token, today, today).weeks.single().days.single { it.date == today }.workouts.map { it.id })
        assertEquals(404, perform(get(ApiPaths.scheduledWorkout(mine.id), register().accessToken)).response.status)
    }

    @Test
    fun `pausing a general plan moves the weeks it had not started, a race plan keeps its race day`() {
        val token = register().accessToken
        val plan = approve(token, draft(token, general).summary.id)
        val paused = perform(postAction(ApiPaths.planPause(plan.summary.id), token)).decode<PlanDto>()
        assertEquals(PlanStatus.PAUSED, paused.summary.status)
        assertEquals(today, paused.summary.pausedOn)
        assertEquals(ErrorCodes.INVALID_STATE, perform(postAction(ApiPaths.planPause(plan.summary.id), token)).problem(409).code)

        // As if it had been paused two weeks ago.
        val pausedOn = today.minus(14, DateTimeUnit.DAY)
        jdbc.sql("update training_plan set paused_on = :d where id = :id")
            .param("d", pausedOn.toJavaLocalDate()).param("id", UUID.fromString(plan.summary.id)).update()
        val resumed = perform(postAction(ApiPaths.planResume(plan.summary.id), token)).decode<PlanDto>()
        assertEquals(PlanStatus.ACTIVE, resumed.summary.status)
        assertNull(resumed.summary.pausedOn)

        // Weeks that had not started on the day it was paused now start on the first Monday from today.
        val notStarted = monday(pausedOn).plus(7, DateTimeUnit.DAY)
        val restart = monday(today.plus(6, DateTimeUnit.DAY))
        val shift = notStarted.daysUntil(restart)
        assertTrue(shift > 0 && shift % 7 == 0, "shift $shift")
        assertEquals(plan.summary.endDate.plus(shift, DateTimeUnit.DAY), resumed.summary.endDate)
        val before = plan.weeks.flatMap { it.workouts }.associate { it.id to it.scheduledOn }
        resumed.weeks.flatMap { it.workouts }.forEach {
            val was = before.getValue(it.id)
            assertEquals(if (was >= notStarted) was.plus(shift, DateTimeUnit.DAY) else was, it.scheduledOn, it.id)
        }
        assertEquals(plan.weeks.mapNotNull { it.phase }, resumed.weeks.mapNotNull { it.phase }, "the same weeks, later")

        // A race plan: the race day stays.
        perform(delete(ApiPaths.plan(plan.summary.id), token))
        val race = approve(token, draft(token, half).summary.id)
        perform(postAction(ApiPaths.planPause(race.summary.id), token))
        jdbc.sql("update training_plan set paused_on = :d where id = :id")
            .param("d", pausedOn.toJavaLocalDate()).param("id", UUID.fromString(race.summary.id)).update()
        val raceResumed = perform(postAction(ApiPaths.planResume(race.summary.id), token)).decode<PlanDto>()
        assertEquals(race.weeks.flatMap { it.workouts }.map { it.scheduledOn }, raceResumed.weeks.flatMap { it.workouts }.map { it.scheduledOn })
        assertEquals(half.raceDate, raceResumed.summary.endDate)
    }

    @Test
    fun `abandoning removes what was left to do, deleting a draft removes it`() {
        val token = register().accessToken
        val plan = approve(token, draft(token, half).summary.id)
        assertEquals(204, perform(delete(ApiPaths.plan(plan.summary.id), token)).response.status)
        val abandoned = perform(get(ApiPaths.plan(plan.summary.id), token)).decode<PlanDto>()
        assertEquals(PlanStatus.ABANDONED, abandoned.summary.status)
        assertEquals(emptyList(), abandoned.weeks.flatMap { it.workouts }.filter { it.scheduledOn >= today })
        val cal = calendar(token, today, today.plus(20, DateTimeUnit.DAY))
        assertNull(cal.currentPlan)
        assertTrue(cal.weeks.flatMap { it.days }.all { it.workouts.isEmpty() && !it.restDay })
        assertEquals(ErrorCodes.INVALID_STATE, perform(delete(ApiPaths.plan(plan.summary.id), token)).problem(409).code)

        val draft = draft(token, general)
        assertEquals(204, perform(delete(ApiPaths.plan(draft.summary.id), token)).response.status)
        assertEquals(404, perform(get(ApiPaths.plan(draft.summary.id), token)).response.status)
    }

    @Test
    fun `a plan that is over can be deleted for good, and only then`() {
        val token = register().accessToken
        val plan = approve(token, draft(token, half).summary.id)
        val id = plan.summary.id
        // A workout of the past, which stopping keeps and deleting doesn't.
        val done = plan.weeks.flatMap { it.workouts }.first().id
        jdbc.sql("update scheduled_workout set scheduled_on = :d where id = :id")
            .param("d", today.minus(1, DateTimeUnit.DAY).toJavaLocalDate()).param("id", UUID.fromString(done)).update()
        assertEquals(ErrorCodes.INVALID_STATE, perform(delete(ApiPaths.pastPlan(id), token)).problem(409).code)
        assertEquals(204, perform(delete(ApiPaths.plan(id), token)).response.status)
        assertEquals(200, perform(get(ApiPaths.scheduledWorkout(done), token)).response.status)
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        assertEquals(emptyList(), calendar(token, yesterday, today).weeks.flatMap { it.days }.flatMap { it.workouts }, "a stopped plan is off the calendar")
        assertTrue(perform(get(ApiPaths.plan(id), token)).decode<PlanDto>().weeks.flatMap { it.workouts }.any { it.id == done }, "and still in its history")

        assertEquals(404, perform(delete(ApiPaths.pastPlan(id), register().accessToken)).response.status, "someone else's")
        assertEquals(204, perform(delete(ApiPaths.pastPlan(id), token)).response.status)
        assertEquals(404, perform(get(ApiPaths.plan(id), token)).response.status)
        assertEquals(404, perform(get(ApiPaths.scheduledWorkout(done), token)).response.status)
        assertEquals(404, perform(delete(ApiPaths.pastPlan(id), token)).response.status)
    }

    @Test
    fun `strength goes beside the runs, and can change later`() {
        val token = register().accessToken
        fun PlanDto.strength() = weeks.flatMap { it.workouts }.filter { it.definition.sport == Sport.STRENGTH }
        fun PlanDto.runs() = weeks.flatMap { it.workouts }.filter { it.definition.sport == Sport.RUNNING }
        fun set(id: String, perWeek: Int) = perform(put(ApiPaths.planStrength(id), SetPlanStrengthRequest(perWeek), token))
        assertTrue(perform(post(ApiPaths.PLAN_DRAFTS, half.copy(strengthPerWeek = 3), token)).response.status in 400..499)

        val without = draft(token, half)
        assertEquals(emptyList(), without.strength())
        val draft = draft(token, half.copy(strengthPerWeek = 2))
        assertEquals(2, draft.inputs.strengthPerWeek)
        assertTrue(draft.strength().isNotEmpty() && draft.strength().all { it.role == null && it.scheduledOn.dayOfWeek.isoDayNumber !in listOf(1, 5) })
        assertEquals(without.weeks.map { it.planned }, draft.weeks.map { it.planned }, "not running")

        val plan = approve(token, draft.summary.id)
        val id = plan.summary.id
        val fewer = set(id, 1).decode<PlanDto>()
        assertTrue(fewer.strength().size in 1..<plan.strength().size)
        assertEquals(plan.runs().map { it.id to it.version }, fewer.runs().map { it.id to it.version })
        assertEquals(emptyList(), set(id, 0).decode<PlanDto>().strength())
        assertTrue(set(id, 3).response.status in 400..499)
        assertEquals(404, perform(put(ApiPaths.planStrength(id), SetPlanStrengthRequest(1), register().accessToken)).response.status)
        perform(postAction(ApiPaths.planPause(id), token))
        assertEquals(ErrorCodes.INVALID_STATE, set(id, 1).problem(409).code)
    }

    @Test
    fun `zones and paces come from the watch and the last weeks' runs`() {
        val token = register().accessToken
        fun zones() = perform(get(ApiPaths.RUNNING_ZONES, token)).decode<RunningZonesDto>()
        fun run(daysAgo: Int, spec: FitFixtures.Spec) = importFit(
            token, FitFixtures.activity(spec.copy(start = today.minus(daysAgo, DateTimeUnit.DAY).toJavaLocalDate().atTime(6, 0).toInstant(ZoneOffset.UTC))),
        )
        assertEquals(RunningZonesDto(), zones(), "nothing known")
        run(60, FitFixtures.Spec(speedMps = 4.5))
        assertNull(zones().paces, "two months old")
        run(3, FitFixtures.Spec())
        val paces = assertNotNull(zones().paces)
        assertTrue(paces.intervalSecondsPerKm < paces.tempoSecondsPerKm && paces.tempoSecondsPerKm < paces.easySecondsPerKm, "$paces")
        assertEquals(listOf(0, 0, 0), listOf(paces.easySecondsPerKm % 5, paces.tempoSecondsPerKm % 5, paces.intervalSecondsPerKm % 5))
        assertEquals(401, perform(get(ApiPaths.RUNNING_ZONES)).response.status)

        // A plan by heart rate: its distances come from those paces, its workouts don't aim at them.
        val byHeart = perform(post(ApiPaths.PLAN_DRAFTS, general, token)).decode<PlanDto>()
        assertNull(byHeart.inputs.paces)
        assertEquals(RunningZonesDto.METHOD, byHeart.inputs.paceMethod)
        assertEquals(paces.easySecondsPerKm, byHeart.inputs.zonePacesSecondsPerKm[2])
        assertNull(PlanAdvisor.pacesOf(byHeart.inputs), "nothing to suggest changing")
    }

    @Test
    fun `how long a race takes goes by recent runs, not by old records`() {
        val token = register().accessToken
        fun length(query: String) = perform(get("${ApiPaths.PLAN_LENGTH}?$query", token)).decode<PlanLengthDto>()
        fun run(daysAgo: Int) = importFit(
            token,
            FitFixtures.activity(FitFixtures.Spec(start = today.minus(daysAgo, DateTimeUnit.DAY).toJavaLocalDate().atTime(6, 0).toInstant(ZoneOffset.UTC))),
        )
        assertEquals(PlanLengthReason.VOLUME, length("goal=HALF_MARATHON").reason, "no runs yet")
        run(daysAgo = 56)
        assertEquals(PlanLengthReason.UNKNOWN_LEVEL, length("goal=HALF_MARATHON&targetTimeSeconds=5400").reason, "eight weeks old")
        run(daysAgo = 3)
        assertEquals(PlanLengthDto(51, PlanLengthReason.TOO_FAR), length("goal=HALF_MARATHON&targetTimeSeconds=5400"), "1:30 from a 25-minute 5K")
        assertEquals(PlanLengthReason.VOLUME, length("goal=HALF_MARATHON&targetTimeSeconds=7200").reason, "two hours is within reach")
        assertEquals("NOT_A_RACE", perform(get("${ApiPaths.PLAN_LENGTH}?goal=GENERAL_FITNESS", token)).problem(400).fieldErrors.single().code)
    }

    @Test
    fun `inputs that do not work are explained field by field`() {
        val token = register().accessToken
        fun codes(req: CreatePlanDraftRequest) = perform(post(ApiPaths.PLAN_DRAFTS, req, token)).problem(400).fieldErrors.map { "${it.field}:${it.code}" }
        assertEquals(listOf("raceDate:TOO_SOON"), codes(half.copy(raceDate = today.plus(20, DateTimeUnit.DAY))))
        assertEquals(listOf("startDate:IN_PAST"), codes(general.copy(startDate = today.minus(1, DateTimeUnit.DAY))))
        assertEquals(listOf("recentResult:OUT_OF_RANGE"), codes(half.copy(paces = null, recentResult = RecentResultDto(400, 60))))
        assertEquals(listOf("paces:OUT_OF_ORDER"), codes(half.copy(paces = PlanPacesDto(300, 320, 250))))
        assertEquals(listOf("paces:OUT_OF_RANGE"), codes(half.copy(paces = PlanPacesDto(330, 275, 100))))
        assertEquals(listOf("restDays:OUT_OF_RANGE", "longRunDay:OUT_OF_RANGE"), codes(general.copy(restDays = listOf(8), longRunDay = 0)))
        assertEquals(listOf("weeks:OUT_OF_RANGE"), codes(general.copy(weeks = 30)))
        assertEquals(listOf("runDaysPerWeek:OUT_OF_RANGE"), codes(general.copy(runDaysPerWeek = 2)))

        fun calendarCodes(query: String) = perform(get("${ApiPaths.CALENDAR}?$query", token)).problem(400).fieldErrors.map { "${it.field}:${it.code}" }
        assertEquals(listOf("from:REQUIRED", "to:REQUIRED"), calendarCodes(""))
        assertEquals(listOf("from:INVALID_DATE"), calendarCodes("from=14.12.2026&to=$today"))
        assertEquals(listOf("to:BEFORE_FROM"), calendarCodes("from=$today&to=${today.minus(1, DateTimeUnit.DAY)}"))
        assertEquals(listOf("to:TOO_FAR"), calendarCodes("from=$today&to=${today.plus(100, DateTimeUnit.DAY)}"))
        assertNotEquals(400, perform(get("${ApiPaths.CALENDAR}?from=$today&to=${today.plus(99, DateTimeUnit.DAY)}", token)).response.status)
    }

    private fun monday(date: LocalDate) = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    private fun draft(token: String, req: CreatePlanDraftRequest): PlanDto {
        val res = perform(post(ApiPaths.PLAN_DRAFTS, req, token))
        assertEquals(201, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun approve(token: String, id: String): PlanDto {
        val res = perform(postAction(ApiPaths.planApprove(id), token))
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun plans(token: String) = perform(get(ApiPaths.PLANS, token)).decode<PlanListDto>()

    private fun calendar(token: String, from: LocalDate, to: LocalDate): CalendarDto {
        val res = perform(get("${ApiPaths.CALENDAR}?from=$from&to=$to", token))
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun updated(token: String, w: ScheduledWorkoutDto, req: UpdateScheduledWorkoutRequest): ScheduledWorkoutDto {
        val res = perform(patch(ApiPaths.scheduledWorkout(w.id), req, token).header("If-Match", "\"${w.version}\""))
        assertEquals(200, res.response.status, res.response.contentAsString)
        assertEquals("\"${w.version + 1}\"", res.response.getHeader("ETag"))
        return res.decode()
    }
}
