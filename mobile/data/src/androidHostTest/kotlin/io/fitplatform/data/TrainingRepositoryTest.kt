package io.fitplatform.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plan.AdviceDto
import io.fitplatform.contracts.api.plan.AdviceKind
import io.fitplatform.contracts.api.plan.CalendarDayDto
import io.fitplatform.contracts.api.plan.CalendarDto
import io.fitplatform.contracts.api.plan.CalendarWeekDto
import io.fitplatform.contracts.api.plan.ComplianceSummaryDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.InputSource
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.MatchMethod
import io.fitplatform.contracts.api.plan.PlanAdviceDto
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.PlanEffort
import io.fitplatform.contracts.api.plan.PlanFocus
import io.fitplatform.contracts.api.plan.PlanInputsDto
import io.fitplatform.contracts.api.plan.PlanStatus
import io.fitplatform.contracts.api.plan.PlanSummaryDto
import io.fitplatform.contracts.api.plan.PlanPacesDto
import io.fitplatform.contracts.api.plan.PlanWishesDto
import io.fitplatform.contracts.api.plan.ReshapePlanRequest
import io.fitplatform.contracts.api.plan.RunFeeling
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutKind
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.plan.SetFeelingRequest
import io.fitplatform.contracts.api.plan.StepAlignment
import io.fitplatform.contracts.api.plan.TimeAway
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.VolumeDto
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.data.api.ApiConfig
import io.fitplatform.data.api.FitApi
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.fitplatform.data.db.FitDatabase
import io.fitplatform.data.repository.SignOutCleanup
import io.fitplatform.data.repository.TrainingRepositoryImpl
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlanDraftInput
import io.fitplatform.domain.PlannedWorkout
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.serialization.KSerializer
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class TrainingRepositoryTest {

    private val userId = "0193d6f2-0000-7000-8000-000000000001"
    private val monday = LocalDate(2026, 12, 7)
    private val nextMonday = LocalDate(2026, 12, 14)

    private fun workout(id: String, on: LocalDate, status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED, version: Long = 0) =
        ScheduledWorkoutDto(
            id = id,
            planId = "plan",
            scheduledOn = on,
            kind = ScheduledWorkoutKind.WORKOUT,
            role = WorkoutRole.EASY,
            definition = WorkoutDefinition(
                sport = Sport.RUNNING,
                name = "Easy run",
                steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(1800))),
            ),
            estimate = WorkoutEstimate(1800, 5400, 40, emptySet()),
            status = status,
            version = version,
            updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
        )

    private fun week(start: LocalDate, vararg workouts: ScheduledWorkoutDto) = CalendarWeekDto(
        startsOn = start,
        planId = "plan",
        planned = VolumeDto(workouts.sumOf { it.estimate.durationSeconds ?: 0 }, 0, true),
        actual = VolumeDto(0, 0, true),
        days = (0 until 7).map { i ->
            val date = LocalDate.fromEpochDays(start.toEpochDays() + i)
            CalendarDayDto(date, workouts.filter { it.scheduledOn == date }, emptyList(), restDay = false)
        },
    )

    private val plan = PlanSummaryDto(
        id = "plan",
        status = PlanStatus.ACTIVE,
        goal = TrainingGoal.TEN_K,
        startDate = monday,
        endDate = LocalDate(2027, 2, 28),
        createdAt = Instant.parse("2026-12-01T00:00:00Z"),
        version = 1,
    )

    private val inputs = PlanInputsDto(
        runDaysPerWeek = 4, restDays = listOf(1), restDaysSource = InputSource.PROFILE, longRunDay = 7,
        currentWeeklySeconds = 10_800, currentWeeklySource = InputSource.ACTIVITIES, longestRecentRunSeconds = 3600, longestRecentRunSource = InputSource.ACTIVITIES,
    )

    private inner class Harness(val server: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) {
        val requests = mutableListOf<HttpRequestData>()
        val session = SessionManager(MemoryTokenStore(StoredTokens(userId, "access", "refresh")))
        val api = FitApi(MockEngine { req -> requests += req; server(req) }, ApiConfig("http://test.local/"), session)
        val db = FitDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { FitDatabase.Schema.create(it) })
        val folder: File = Files.createTempDirectory("watch-file").toFile()
        val repo = TrainingRepositoryImpl(api, db, session, Dispatchers.Unconfined, folder = Path(folder.path))

        init {
            SignOutCleanup(session, db)
        }
    }

    private fun <T> MockRequestHandleScope.json(s: KSerializer<T>, body: T) =
        respond(ContractsJson.encodeToString(s, body), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(status: Int, code: String) = respond(
        ContractsJson.encodeToString(ApiProblem.serializer(), ApiProblem(title = code, status = status, code = code, detail = "Not now")),
        HttpStatusCode.fromValue(status),
        headersOf(HttpHeaders.ContentType, ApiPaths.PROBLEM_CONTENT_TYPE),
    )

    private suspend fun HttpRequestData.bodyText() = body.toByteArray().decodeToString()

    private fun calendar(vararg weeks: CalendarWeekDto) =
        CalendarDto(weeks.first().startsOn, weeks.last().startsOn, LocalDate(2026, 12, 9), plan, weeks.toList())

    @Test
    fun fetchedWeeksOpenOfflineWithThePlan() = runTest {
        var online = true
        val h = Harness {
            if (!online) throw IOException("offline")
            json(CalendarDto.serializer(), calendar(week(monday, workout("w1", LocalDate(2026, 12, 9))), week(nextMonday)))
        }
        val fresh = assertIs<Outcome.Success<*>>(h.repo.refreshCalendar(LocalDate(2026, 12, 9), LocalDate(2026, 12, 15))).value
        assertEquals(listOf("2026-12-09", "2026-12-15"), listOf(h.requests[0].url.parameters["from"], h.requests[0].url.parameters["to"]))
        assertEquals(LocalDate(2026, 12, 9), (fresh as io.fitplatform.domain.CalendarSnapshot).today)

        online = false
        assertEquals(Outcome.Failure(AppError.Network), h.repo.refreshCalendar(monday, nextMonday))
        val saved = assertNotNull(h.repo.cachedCalendar(LocalDate(2026, 12, 10), LocalDate(2026, 12, 20)))
        assertEquals(listOf(monday, nextMonday), saved.weeks.map { it.startsOn })
        assertEquals("plan", saved.currentPlan?.id)
        assertNull(saved.today)
        assertEquals(listOf("w1"), saved.weeks[0].days[2].workouts.map { it.id })
        assertEquals("w1", h.repo.cachedWorkout("w1")?.id)

        // Only the weeks asked for; none saved for January.
        assertEquals(listOf(nextMonday), h.repo.cachedCalendar(nextMonday, nextMonday)?.weeks?.map { it.startsOn })
        assertNull(h.repo.cachedCalendar(LocalDate(2027, 1, 4), LocalDate(2027, 1, 10)))
    }

    @Test
    fun changesKeepTheSavedWeeksInStep() = runTest {
        val wed = LocalDate(2026, 12, 9)
        val nextTue = LocalDate(2026, 12, 15)
        val h = Harness { req ->
            val path = req.url.encodedPath
            when {
                path == ApiPaths.CALENDAR ->
                    json(CalendarDto.serializer(), calendar(week(monday, workout("w1", wed), workout("w2", wed)), week(nextMonday)))
                path.endsWith("/skip") -> json(ScheduledWorkoutDto.serializer(), workout("w1", wed, ScheduledWorkoutStatus.SKIPPED, 1))
                req.method == HttpMethod.Patch -> {
                    assertEquals("\"1\"", req.headers[ApiPaths.HEADER_IF_MATCH])
                    assertEquals(nextTue, ContractsJson.decodeFromString(UpdateScheduledWorkoutRequest.serializer(), req.bodyText()).scheduledOn)
                    json(ScheduledWorkoutDto.serializer(), workout("w1", nextTue, version = 2))
                }
                req.method == HttpMethod.Delete -> respond("", HttpStatusCode.NoContent)
                else -> error("unexpected ${req.method} $path")
            }
        }
        h.repo.refreshCalendar(monday, nextMonday)

        h.repo.skip("w1")
        assertEquals(ScheduledWorkoutStatus.SKIPPED, h.repo.cachedWorkout("w1")?.status)

        assertIs<Outcome.Success<*>>(h.repo.move("w1", nextTue, expectedVersion = 1))
        val saved = assertNotNull(h.repo.cachedCalendar(monday, nextMonday))
        assertEquals(listOf("w2"), saved.weeks[0].days[2].workouts.map { it.id })
        assertEquals(listOf("w1"), saved.weeks[1].days[1].workouts.map { it.id })

        h.repo.delete("w2")
        assertTrue(assertNotNull(h.repo.cachedCalendar(monday, monday)).weeks[0].days.all { it.workouts.isEmpty() })
        assertNull(h.repo.cachedWorkout("w2"))
    }

    @Test
    fun aNewOrChangedWorkoutIsSavedOnItsDay() = runTest {
        val thu = LocalDate(2026, 12, 10)
        val mine = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "Hill reps",
            steps = listOf(WorkoutStep.Repeat(6, listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(60))))),
        )
        val h = Harness { req ->
            val path = req.url.encodedPath
            when {
                path == ApiPaths.CALENDAR -> json(CalendarDto.serializer(), calendar(week(monday, workout("w1", thu))))
                req.method == HttpMethod.Post && path == ApiPaths.SCHEDULED_WORKOUTS -> {
                    assertEquals("key-1", req.headers[ApiPaths.HEADER_IDEMPOTENCY_KEY])
                    val body = ContractsJson.decodeFromString(CreateScheduledWorkoutRequest.serializer(), req.bodyText())
                    assertEquals(thu, body.scheduledOn)
                    json(ScheduledWorkoutDto.serializer(), workout("mine", body.scheduledOn).copy(planId = null, role = null, definition = body.definition))
                }
                req.method == HttpMethod.Patch -> {
                    val body = ContractsJson.decodeFromString(UpdateScheduledWorkoutRequest.serializer(), req.bodyText())
                    assertNull(body.scheduledOn, "an edit leaves the day alone")
                    json(ScheduledWorkoutDto.serializer(), workout("w1", thu, version = 1).copy(definition = assertNotNull(body.definition)))
                }
                else -> error("unexpected ${req.method} $path")
            }
        }
        h.repo.refreshCalendar(monday, monday)

        val created = assertIs<Outcome.Success<PlannedWorkout>>(h.repo.create(thu, mine, requestKey = "key-1")).value
        assertNull(created.planId)
        val day = assertNotNull(h.repo.cachedCalendar(monday, monday)).weeks[0].days[3]
        assertEquals(listOf("w1", "mine"), day.workouts.map { it.id })

        assertIs<Outcome.Success<*>>(h.repo.edit("w1", mine.copy(name = "Hills, shorter"), expectedVersion = 0))
        assertEquals("Hills, shorter", h.repo.cachedWorkout("w1")?.definition?.name)
        assertEquals(listOf("w1", "mine"), assertNotNull(h.repo.cachedCalendar(monday, monday)).weeks[0].days[3].workouts.map { it.id })
    }

    @Test
    fun comparisonIsSavedAndDroppedWhenUnmatched() = runTest {
        val wed = LocalDate(2026, 12, 9)
        var matched = true
        val h = Harness { req ->
            val path = req.url.encodedPath
            when {
                path.endsWith("/comparison") && matched -> json(
                    WorkoutComparisonDto.serializer(),
                    WorkoutComparisonDto(
                        workoutId = "w1",
                        activityId = "a1",
                        matchedBy = MatchMethod.MANUAL,
                        matchedAt = Instant.parse("2026-12-09T08:00:00Z"),
                        summary = ComplianceSummaryDto(StepAlignment.WHOLE, 1, 1, 90, 1800.0, 5400.0),
                        steps = emptyList(),
                        repeats = emptyList(),
                        notes = emptyList(),
                    ),
                )
                path.endsWith("/comparison") -> problem(409, "INVALID_STATE")
                path.endsWith("/match") -> {
                    assertEquals("a1", ContractsJson.decodeFromString(MatchActivityRequest.serializer(), req.bodyText()).activityId)
                    json(ScheduledWorkoutDto.serializer(), workout("w1", wed, ScheduledWorkoutStatus.COMPLETED, 1))
                }
                path.endsWith("/unmatch") -> json(ScheduledWorkoutDto.serializer(), workout("w1", wed, version = 2))
                else -> error("unexpected $path")
            }
        }
        h.repo.match("w1", "a1")
        assertEquals("a1", assertIs<Outcome.Success<io.fitplatform.domain.WorkoutComparison>>(h.repo.comparison("w1")).value.activityId)
        assertEquals(90, h.repo.cachedComparison("w1")?.summary?.inTargetPercent)

        h.repo.unmatch("w1")
        assertNull(h.repo.cachedComparison("w1"))

        // Unmatched on another device: the server says so and the saved copy goes.
        h.repo.match("w1", "a1")
        h.repo.comparison("w1")
        matched = false
        assertIs<Outcome.Failure>(h.repo.comparison("w1"))
        assertNull(h.repo.cachedComparison("w1"))
    }

    @Test
    fun aDraftRequestCarriesOnlyWhatTheUserEntered() = runTest {
        val h = Harness { req ->
            val body = ContractsJson.decodeFromString(CreatePlanDraftRequest.serializer(), req.bodyText())
            assertEquals(listOf(1, 5), body.restDays)
            assertEquals(PlanPacesDto(330, 275, 255), body.paces)
            assertNull(body.recentResult, "older apps' field: not sent")
            assertNull(body.currentWeeklySeconds)
            problem(400, "VALIDATION_FAILED")
        }
        val result = h.repo.createDraft(
            PlanDraftInput(
                goal = TrainingGoal.TEN_K,
                raceDate = LocalDate(2027, 3, 14),
                runDaysPerWeek = 4,
                restDays = setOf(5, 1),
                longRunDay = 7,
                paces = PlanPacesDto(330, 275, 255),
            ),
        )
        assertIs<AppError.Validation>(assertIs<Outcome.Failure>(result).error)
        assertTrue(h.requests.single().url.encodedPath == ApiPaths.PLAN_DRAFTS)
    }

    @Test
    fun aPlanForAPurposeSendsWhatWasWishedFor() = runTest {
        val wishes = PlanWishesDto(effort = PlanEffort.HARDER, hills = false, maxRunSeconds = 3600)
        val made = PlanDto(plan.copy(goal = TrainingGoal.GENERAL_FITNESS, focus = PlanFocus.COMEBACK), inputs, emptyList(), "test", "1", emptyList())
        val h = Harness { req ->
            val body = ContractsJson.decodeFromString(CreatePlanDraftRequest.serializer(), req.bodyText())
            assertEquals(PlanFocus.COMEBACK to wishes, body.focus to body.wishes)
            assertEquals(TimeAway.MONTHS to 14_400, body.away to body.usualWeeklySeconds)
            json(PlanDto.serializer(), made)
        }
        val input = PlanDraftInput(TrainingGoal.GENERAL_FITNESS, weeks = 10, runDaysPerWeek = 4, longRunDay = 7, focus = PlanFocus.COMEBACK, wishes = wishes, away = TimeAway.MONTHS, usualWeeklySeconds = 14_400)
        assertEquals(PlanFocus.COMEBACK, assertIs<Outcome.Success<io.fitplatform.domain.Plan>>(h.repo.createDraft(input)).value.summary.focus)
    }

    @Test
    fun howARunFeltIsSavedAndTheSuggestionsThatBuildAnewAreAskedFor() = runTest {
        val wed = LocalDate(2026, 12, 9)
        val advice = AdviceDto("a1", AdviceKind.FIT_TO_RUNS, plannedSeconds = 24_000, ranSeconds = 12_000, from = nextMonday)
        val h = Harness { req ->
            when (req.url.encodedPath) {
                ApiPaths.CALENDAR -> json(CalendarDto.serializer(), calendar(week(monday, workout("w1", wed, ScheduledWorkoutStatus.COMPLETED))))
                ApiPaths.scheduledWorkoutFeeling("w1") -> {
                    val felt = ContractsJson.decodeFromString(SetFeelingRequest.serializer(), req.bodyText()).feeling
                    json(ScheduledWorkoutDto.serializer(), workout("w1", wed, ScheduledWorkoutStatus.COMPLETED, version = 1).copy(feeling = felt))
                }
                ApiPaths.PLAN_ADVICE, ApiPaths.PLAN_ADVICE_ACCEPT -> {
                    assertEquals("true", req.url.parameters["reshape"])
                    json(PlanAdviceDto.serializer(), PlanAdviceDto(advice))
                }
                ApiPaths.planReshape("plan") -> {
                    assertEquals(ReshapePlanRequest(runDaysPerWeek = 3), ContractsJson.decodeFromString(ReshapePlanRequest.serializer(), req.bodyText()))
                    json(PlanDto.serializer(), PlanDto(plan, inputs, emptyList(), "test", "1", emptyList()))
                }
                else -> error("unexpected ${req.url}")
            }
        }
        h.repo.refreshCalendar(monday, monday)
        assertIs<Outcome.Success<*>>(h.repo.setFeeling("w1", RunFeeling.HARD))
        assertEquals(RunFeeling.HARD, h.repo.cachedWorkout("w1")?.feeling, "saved with its week")
        val news = assertIs<Outcome.Success<io.fitplatform.domain.PlanNews>>(h.repo.planNews()).value.advice
        assertEquals(listOf(24_000, 12_000, nextMonday), listOf(news?.plannedSeconds, news?.ranSeconds, news?.from))
        assertIs<Outcome.Success<*>>(h.repo.answerAdvice("a1", accept = true))
        assertIs<Outcome.Success<*>>(h.repo.reshape("plan", ReshapePlanRequest(runDaysPerWeek = 3)))
    }

    @Test
    fun aWorkoutsWatchFileIsNamedByItsDayAndAFailureLeavesNone() = runTest {
        var ok = true
        val thu = LocalDate(2026, 12, 10)
        val h = Harness { req ->
            when {
                req.url.encodedPath == ApiPaths.scheduledWorkout("w1") -> json(ScheduledWorkoutDto.serializer(), workout("w1", thu))
                req.url.encodedPath != ApiPaths.scheduledWorkoutFit("w1") -> error("unexpected")
                ok -> respond(byteArrayOf(14, 16, 0, 7), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/vnd.ant.fit"))
                else -> problem(400, ErrorCodes.VALIDATION_FAILED)
            }
        }
        val planned = (h.repo.workout("w1") as Outcome.Success).value

        val file = (h.repo.watchFile(planned) as Outcome.Success).value
        assertEquals("workout-2026-12-10.fit", file.name)
        assertContentEquals(byteArrayOf(14, 16, 0, 7), File(file.path).readBytes())
        File(file.path).delete()

        ok = false
        assertIs<AppError.Validation>(assertIs<Outcome.Failure>(h.repo.watchFile(planned)).error)
        assertTrue(h.folder.listFiles().isNullOrEmpty(), "no half-written file left behind")
    }

    @Test
    fun signingOutForgetsTheSavedCalendar() = runTest {
        val h = Harness { req ->
            if (req.url.encodedPath == ApiPaths.CALENDAR) {
                json(CalendarDto.serializer(), calendar(week(monday, workout("w1", LocalDate(2026, 12, 9)))))
            } else {
                error("unexpected")
            }
        }
        h.repo.refreshCalendar(monday, monday)
        h.session.signedOut()
        assertNull(h.repo.cachedCalendar(monday, monday))
        assertTrue(h.db.cachedCalendarQueries.selectWeeks(userId, "2000-01-01", "2100-01-01").executeAsList().isEmpty())
        assertNull(h.db.cachedCalendarQueries.selectState(userId).executeAsOneOrNull())
    }
}
