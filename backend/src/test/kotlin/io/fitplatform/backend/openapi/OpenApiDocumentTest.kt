package io.fitplatform.backend.openapi

import io.fitplatform.backend.admin.AdminCrewRequest
import io.fitplatform.backend.admin.AdminMessageRequest
import io.fitplatform.backend.admin.AdminPaths
import io.fitplatform.backend.admin.AdminPersonRequest
import io.fitplatform.backend.admin.AdminReportDto
import io.fitplatform.backend.admin.AdminReportRequest
import io.fitplatform.backend.admin.AdminSwitchRequest
import io.fitplatform.backend.admin.CrewAction
import io.fitplatform.backend.admin.PersonAction
import io.fitplatform.backend.admin.ReportAction
import io.fitplatform.backend.admin.Switch
import io.fitplatform.backend.putAction
import io.fitplatform.backend.testJpeg
import io.fitplatform.contracts.api.CrashReportRequest
import io.fitplatform.contracts.api.account.AgreeRequest
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.contracts.api.account.UpdateAccountRequest
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.friends.AddFriendRequest
import io.fitplatform.contracts.api.friends.Audience
import io.fitplatform.contracts.api.friends.BattleAnswerRequest
import io.fitplatform.contracts.api.friends.BattleRequest
import io.fitplatform.contracts.api.friends.BetAnswerRequest
import io.fitplatform.contracts.api.friends.BetRequest
import io.fitplatform.contracts.api.friends.BirthdaySharingRequest
import io.fitplatform.contracts.api.friends.CheerRequest
import io.fitplatform.contracts.api.friends.CommentRequest
import io.fitplatform.contracts.api.friends.CrewRequest
import io.fitplatform.contracts.api.friends.FriendsDto
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.friends.LiveCheer
import io.fitplatform.contracts.api.friends.LiveCheerRequest
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.friends.NewCrewRequest
import io.fitplatform.contracts.api.friends.PrivacyDto
import io.fitplatform.contracts.api.friends.RelayRequest
import io.fitplatform.contracts.api.friends.RivalRequest
import io.fitplatform.contracts.api.friends.RunSharingRequest
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.SaveGymSessionRequest
import io.fitplatform.contracts.api.health.HealthActivityDto
import io.fitplatform.contracts.api.health.HealthDayDto
import io.fitplatform.contracts.api.health.HealthRequest
import io.fitplatform.contracts.api.integration.GarminKeyRequest
import io.fitplatform.contracts.api.journey.CitiesDto
import io.fitplatform.contracts.api.journey.JourneyDto
import io.fitplatform.contracts.api.journey.NewJourneyRequest
import io.fitplatform.contracts.api.journey.NewLetterRequest
import io.fitplatform.contracts.api.plan.AdviceAnswerRequest
import io.fitplatform.contracts.api.plan.BreakReason
import io.fitplatform.contracts.api.plan.CreatePlanBreakRequest
import io.fitplatform.contracts.api.plan.PlanBreakDto
import io.fitplatform.contracts.api.plan.SetPlanStrengthRequest
import io.fitplatform.contracts.api.plus.PlusGiftRequest
import io.fitplatform.contracts.api.plus.PlusPurchaseRequest
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.contracts.api.rank.TownRankRequest
import io.fitplatform.contracts.api.safety.BlockRequest
import io.fitplatform.contracts.api.safety.ReportReason
import io.fitplatform.contracts.api.safety.ReportRequest
import io.fitplatform.contracts.api.safety.SafetyRunRequest
import io.fitplatform.contracts.api.streets.SegmentRequest
import io.fitplatform.contracts.api.streets.StreetSharingRequest
import java.util.UUID
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ShoeChangeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.activity.NewShoeRequest
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.ActivityMetrics
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.journey.Cities
import io.fitplatform.backend.patch
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.account.DeleteAccountRequest
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.MatchActivityRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.RecentResultDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.WorkoutComparisonDto
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.api.progress.SetGarminPredictionRequest
import io.fitplatform.contracts.api.integration.ConnectIntervalsRequest
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlin.time.Duration.Companion.days
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.fitplatform.backend.coach.ScriptedCoachModel
import io.fitplatform.contracts.api.coach.CoachAnswer
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.ProposedChange
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.server.PathContainer
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.RequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import org.springframework.web.util.pattern.PathPatternParser
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock

/**
 * Keeps backend/openapi.json true to the code. The first test fails when the committed document differs from
 * what the code generates (`./gradlew :backend:updateOpenApi` rewrites it). The second sends real requests to
 * every operation and checks each request and response against the document, so a schema that does not match
 * the JSON on the wire fails too.
 */
class OpenApiDocumentTest : IntegrationTest() {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private lateinit var mappings: RequestMappingHandlerMapping

    @Autowired
    private lateinit var coachModel: ScriptedCoachModel

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var cities: Cities

    private val document: JsonObject by lazy { OpenApiGenerator(mappings).generate() }

    @Test
    fun `the committed document matches the code`() {
        val file = Path.of(System.getProperty("fitplatform.openapi.file") ?: "openapi.json")
        val generated = Pretty.encodeToString(JsonObject.serializer(), document) + "\n"
        if (System.getProperty("fitplatform.openapi.write") == "true") {
            Files.writeString(file, generated)
            return
        }
        val committed = if (Files.exists(file)) Files.readString(file).replace("\r\n", "\n") else ""
        if (committed != generated) {
            fail("$file does not match the code ${firstDifference(committed, generated)}. Run ./gradlew :backend:updateOpenApi and commit the result.")
        }
    }

    @Test
    fun `real requests and responses match the document`() {
        val api = Conformance()
        val password = "correct horse battery"
        val email = uniqueEmail()

        api.call("authRegister", 201, post(ApiPaths.AUTH_REGISTER, RegisterRequest(email, password, "Doc Runner", "Europe/Belgrade")))
        api.call("authForgotPassword", 503, post(ApiPaths.AUTH_FORGOT_PASSWORD, ForgotPasswordRequest(email)))
        api.call("authResetPassword", 503, post(ApiPaths.AUTH_RESET_PASSWORD, ResetPasswordRequest(email, "123456", password)))
        val login = api.call("authLogin", 200, post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).decode<TokenResponse>()
        val tokens = api.call("authRefresh", 200, post(ApiPaths.AUTH_REFRESH, RefreshRequest(login.refreshToken))).decode<TokenResponse>()
        val token = tokens.accessToken

        // Every optional profile field filled in, so the response shows all of them.
        val read = api.call("profileGet", 200, get(ApiPaths.ME_PROFILE, token))
        val profile = read.decode<ProfileDto>()
        val update = UpdateProfileRequest(
            profile.displayName, profile.timezone, profile.unitSystem, LocalDate(1990, 5, 1), Sex.FEMALE,
            heightCm = 168.0, weightKg = 60.5, maxHr = 188, restingHr = 48, preferredRestDays = listOf(1, 5),
        )
        api.call("profileUpdate", 200, put(ApiPaths.ME_PROFILE, update, token).header(ApiPaths.HEADER_IF_MATCH, read.response.getHeader("ETag")!!))

        val upload = MockMvcRequestBuilders.multipart(ApiPaths.ACTIVITIES_IMPORT)
            .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "interval-run.fit", "application/octet-stream", FitFixtures.intervalRun()))
            .header("Authorization", "Bearer $token")
        val id = assertNotNull(api.call("activityImport", 200, upload).decode<ImportResultDto>().items.single().activityId)

        api.call(
            "activityList", 200,
            get(ApiPaths.ACTIVITIES, token).param("sport", "RUNNING").param("from", "2020-01-01T00:00:00Z").param("limit", "10"),
        )
        api.call("activityDetail", 200, get(ApiPaths.activity(id), token))
        api.call("activityStreams", 200, get(ApiPaths.activityStreams(id), token).param("metrics", "HR,SPEED,LAT,LNG").param("maxPoints", "100"))
        api.call("activityRecords", 200, get(ApiPaths.ME_RECORDS, token))
        api.call("syncChanges", 200, get(ApiPaths.SYNC_CHANGES, token).param("since", "0"))

        // Plans, every optional input given. Then the calendar and every change to a workout, with a definition that
        // uses every kind of step, duration and target a run can have.
        val today = Clock.System.todayIn(TimeZone.of("Europe/Belgrade"))
        val request = CreatePlanDraftRequest(
            goal = TrainingGoal.HALF_MARATHON,
            raceDate = today.plus(70, DateTimeUnit.DAY),
            targetTimeSeconds = 6300,
            startDate = today,
            runDaysPerWeek = 4,
            restDays = listOf(1, 5),
            longRunDay = 7,
            currentWeeklySeconds = 3 * 3600,
            longestRecentRunSeconds = 75 * 60,
            recentResult = RecentResultDto(10_000, 48 * 60),
        )
        val planId = api.call("planCreateDraft", 201, post(ApiPaths.PLAN_DRAFTS, request, token)).decode<PlanDto>().summary.id
        api.call("planList", 200, get(ApiPaths.PLANS, token))
        api.call("planGet", 200, get(ApiPaths.plan(planId), token))
        api.call("planLetterGet", 200, get(ApiPaths.planLetter(planId), token))
        api.call("planLetterWrite", if (request.raceDate != null) 201 else 409, post(ApiPaths.planLetter(planId), NewLetterRequest("Remember the hills."), token))
        api.call("planLetterWrite", 400, post(ApiPaths.planLetter(planId), NewLetterRequest(" "), token))
        api.call("planLetterGet", 200, get(ApiPaths.planLetter(planId), token))
        api.call("planLetterGet", 404, get(ApiPaths.planLetter(UUID.randomUUID().toString()), token))
        // Running to a city: picked, on its way, given up.
        val city = api.call("journeyCities", 200, get(ApiPaths.CITIES, token).param("q", "Skopje")).decode<CitiesDto>().cities.first()
        val journey = api.call("journeyStart", 201, post(ApiPaths.JOURNEYS, NewJourneyRequest(city.id), token)).decode<JourneyDto>()
        api.call("journeyStart", 400, post(ApiPaths.JOURNEYS, NewJourneyRequest("0"), token))
        api.call("journeyAll", 200, get(ApiPaths.JOURNEYS, token))
        api.call("journeyDelete", 204, delete(ApiPaths.journey(journey.id), token))
        api.call("journeyDelete", 404, delete(ApiPaths.journey(journey.id), token))
        val plan = api.call("planApprove", 200, postAction(ApiPaths.planApprove(planId), token)).decode<PlanDto>()
        api.call("calendarGet", 200, get(ApiPaths.CALENDAR, token).param("from", "$today").param("to", "${today.plus(13, DateTimeUnit.DAY)}"))

        val everyStep = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "Every kind of step",
            description = "For the API document",
            steps = listOf(
                WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600), StepTarget.HeartRateZone(2), notes = "Easy"),
                WorkoutStep.Repeat(
                    3,
                    listOf(
                        WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(1000), StepTarget.Pace(260, 5)),
                        WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(120)),
                    ),
                ),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.LapButton, StepTarget.HeartRate(150, 165)),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.HeartRateBelow(130), StepTarget.Speed(2.5, 3.0)),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.HeartRateAbove(170), StepTarget.Cadence(170, 180)),
                WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(300), StepTarget.Power(250, 300)),
                WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(600)),
            ),
        )
        val easy = plan.weeks.flatMap { it.workouts }.first { it.role == WorkoutRole.EASY }.id
        val workout = api.call("scheduledWorkoutGet", 200, get(ApiPaths.scheduledWorkout(easy), token))
        api.call(
            "scheduledWorkoutUpdate", 200,
            patch(ApiPaths.scheduledWorkout(easy), UpdateScheduledWorkoutRequest(definition = everyStep), token)
                .header(ApiPaths.HEADER_IF_MATCH, workout.response.getHeader("ETag")!!),
        )
        api.call("scheduledWorkoutSkip", 200, postAction(ApiPaths.scheduledWorkoutSkip(easy), token))
        api.call("scheduledWorkoutUnskip", 200, postAction(ApiPaths.scheduledWorkoutUnskip(easy), token))
        val own = api.call("scheduledWorkoutCreate", 201, post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, everyStep), token))
            .decode<ScheduledWorkoutDto>()
        api.call("scheduledWorkoutDelete", 204, delete(ApiPaths.scheduledWorkout(own.id), token))
        api.call("planAdviceGet", 200, get(ApiPaths.PLAN_ADVICE, token))
        api.call("planAdviceGet", 401, get(ApiPaths.PLAN_ADVICE))
        api.call("planAdviceAccept", 409, post(ApiPaths.PLAN_ADVICE_ACCEPT, AdviceAnswerRequest("old"), token))
        api.call("planAdviceDecline", 409, post(ApiPaths.PLAN_ADVICE_DECLINE, AdviceAnswerRequest("old"), token))
        val away = CreatePlanBreakRequest(BreakReason.AWAY, today, today.plus(2, DateTimeUnit.DAY))
        val pause = api.call("planAdviceStartBreak", 201, post(ApiPaths.PLAN_BREAKS, away, token)).decode<PlanBreakDto>()
        api.call("planAdviceStartBreak", 409, post(ApiPaths.PLAN_BREAKS, away, token))
        api.call("planAdviceStartBreak", 400, post(ApiPaths.PLAN_BREAKS, away.copy(to = today.plus(90, DateTimeUnit.DAY)), token))
        api.call("planAdviceEndBreak", 204, delete(ApiPaths.planBreak(pause.id), token))
        api.call("planAdviceEndBreak", 404, delete(ApiPaths.planBreak(pause.id), token))
        api.call("planSetStrength", 200, put(ApiPaths.planStrength(planId), SetPlanStrengthRequest(1), token))
        api.call("planPause", 200, postAction(ApiPaths.planPause(planId), token))
        api.call("planResume", 200, postAction(ApiPaths.planResume(planId), token))
        api.call("planRunningZones", 200, get(ApiPaths.RUNNING_ZONES, token))
        api.call("planLength", 200, get("${ApiPaths.PLAN_LENGTH}?goal=HALF_MARATHON&targetTimeSeconds=5400", token))
        api.call("planLength", 400, get("${ApiPaths.PLAN_LENGTH}?goal=GENERAL_FITNESS", token))
        api.call("planDeletePast", 409, delete(ApiPaths.pastPlan(planId), token))
        api.call("planDelete", 204, delete(ApiPaths.plan(planId), token))
        api.call("planApprove", 409, postAction(ApiPaths.planApprove(planId), token))
        api.call("planDeletePast", 204, delete(ApiPaths.pastPlan(planId), token))
        api.call("planDeletePast", 404, delete(ApiPaths.pastPlan(planId), token))
        api.call("calendarGet", 400, get(ApiPaths.CALENDAR, token))

        // Matching: two workouts of your own today, and the interval run done today. It is matched on import to the
        // one it is step for step (so its comparison has every field), then unmatched and given to the other.
        val intervals = WorkoutDefinition(
            sport = Sport.RUNNING,
            name = "4 × 800 m",
            steps = listOf(
                WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Distance(1500), StepTarget.HeartRateZone(2)),
                WorkoutStep.Repeat(
                    4,
                    listOf(
                        WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(800), StepTarget.Pace(250, 10)),
                        WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Distance(400)),
                    ),
                ),
                WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Distance(1000)),
            ),
        )
        val stepForStep = post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, intervals), token)
        val laps = api.call("scheduledWorkoutCreate", 201, stepForStep).decode<ScheduledWorkoutDto>()
        val mine = api.call("scheduledWorkoutCreate", 201, post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(today, everyStep), token))
            .decode<ScheduledWorkoutDto>()
        val todaysRun = MockMvcRequestBuilders.multipart(ApiPaths.ACTIVITIES_IMPORT)
            .file(
                MockMultipartFile(
                    ApiPaths.IMPORT_FILE_PART, "today.fit", "application/octet-stream",
                    FitFixtures.intervalRun(java.time.LocalDate.parse(today.toString()).atTime(6, 0).toInstant(java.time.ZoneOffset.UTC)),
                ),
            )
            .header("Authorization", "Bearer $token")
        val runId = assertNotNull(api.call("activityImport", 200, todaysRun).decode<ImportResultDto>().items.single().activityId)
        val compared = api.call("scheduledWorkoutComparison", 200, get(ApiPaths.scheduledWorkoutComparison(laps.id), token))
        assertEquals(10, compared.decode<WorkoutComparisonDto>().steps.count { it.actual != null && it.inTargetPercent != null || it.target == StepTarget.Open })
        api.call("scheduledWorkoutFitFile", 200, get(ApiPaths.scheduledWorkoutFit(laps.id), token))
        api.call("scheduledWorkoutUnmatch", 200, postAction(ApiPaths.scheduledWorkoutUnmatch(laps.id), token))
        assertEquals(runId, api.call("scheduledWorkoutGet", 200, get(ApiPaths.scheduledWorkout(mine.id), token)).decode<ScheduledWorkoutDto>().suggestedActivityId)
        api.call("scheduledWorkoutDecline", 200, post(ApiPaths.scheduledWorkoutDecline(mine.id), MatchActivityRequest(runId), token))
        api.call("scheduledWorkoutComparison", 409, get(ApiPaths.scheduledWorkoutComparison(mine.id), token))
        api.call("scheduledWorkoutMatch", 200, post(ApiPaths.scheduledWorkoutMatch(mine.id), MatchActivityRequest(runId), token))
        api.call("scheduledWorkoutComparison", 200, get(ApiPaths.scheduledWorkoutComparison(mine.id), token))
        api.call("calendarGet", 200, get(ApiPaths.CALENDAR, token).param("from", "$today").param("to", "$today"))
        api.call("scheduledWorkoutUnmatch", 200, postAction(ApiPaths.scheduledWorkoutUnmatch(mine.id), token))
        api.call("scheduledWorkoutMatch", 400, post(ApiPaths.scheduledWorkoutMatch(mine.id), MatchActivityRequest("not-an-id"), token))
        // With a profile, runs, a plan and a matched workout, most of the snapshot has values.
        api.call("progressProgress", 200, get("${ApiPaths.PROGRESS}?weeks=12", token))
        api.call("progressProgress", 400, get("${ApiPaths.PROGRESS}?weeks=7", token))
        api.call("progressProgress", 401, get(ApiPaths.PROGRESS))
        api.call("progressSetGarminPrediction", 200, put(ApiPaths.PROGRESS_GARMIN_PREDICTIONS, SetGarminPredictionRequest(5_000.0, 1_272), token))
        api.call("progressSetGarminPrediction", 400, put(ApiPaths.PROGRESS_GARMIN_PREDICTIONS, SetGarminPredictionRequest(3_000.0, 700), token))
        api.call("coachSnapshot", 200, get(ApiPaths.COACH_SNAPSHOT, token))
        api.call("coachSnapshot", 401, get(ApiPaths.COACH_SNAPSHOT))

        // The coach's review, with the test model: one proposal dismissed, one applied.
        coachModel.reset()
        val skip = CoachAnswer("Skip the intervals today: rest.", listOf("running.weeksWithRunning"), emptyList(), listOf(ProposedChange.Skip(laps.id, "Rest.")))
        coachModel.answer(skip, skip)
        val first = api.call("coachReview", 200, postAction(ApiPaths.COACH_ADAPTATIONS_RUN, token)).decode<CoachProposalDto>()
        api.call("coachDismiss", 200, postAction(ApiPaths.coachProposalDismiss(first.id), token))
        val second = api.call("coachReview", 200, postAction(ApiPaths.COACH_ADAPTATIONS_RUN, token)).decode<CoachProposalDto>()
        api.call("coachProposals", 200, get(ApiPaths.COACH_PROPOSALS, token))
        api.call("coachApply", 200, postAction(ApiPaths.coachProposalApply(second.id), token))
        api.call("coachApply", 409, postAction(ApiPaths.coachProposalApply(second.id), token))
        api.call("coachReview", 401, postAction(ApiPaths.COACH_ADAPTATIONS_RUN))
        // What was lifted in a strength activity.
        val gym = importFit(token, FitFixtures.strengthSession())
        api.call("gymWatchSets", 200, get(ApiPaths.activityWatchSets(gym), token))
        api.call("gymWatchSets", 404, get(ApiPaths.activityWatchSets(id), token))
        val lifted = SaveGymSessionRequest(listOf(GymExerciseDto("Bench press", listOf(GymSetDto(reps = 10, weightKg = 60.0)))))
        api.call("gymSave", 200, put(ApiPaths.activityGym(gym), lifted, token))
        api.call("gymSave", 400, put(ApiPaths.activityGym(gym), SaveGymSessionRequest(listOf(GymExerciseDto("Bench press", emptyList()))), token))
        api.call("gymSave", 404, put(ApiPaths.activityGym(id), lifted, token))
        api.call("gymAll", 200, get(ApiPaths.GYM, token))
        api.call("streetsAll", 200, get(ApiPaths.STREETS, token))
        api.call("streetsShare", 200, put(ApiPaths.STREETS_SHARING, StreetSharingRequest(false), token))
        api.call("townRankAll", 200, get(ApiPaths.RANK_TOWN, token))
        api.call("townRankJoin", 200, put(ApiPaths.RANK_TOWN, TownRankRequest(true), token))
        api.call("friendsAll", 200, get(ApiPaths.FRIENDS, token))
        val invite = api.call("friendsInvite", 201, postAction(ApiPaths.FRIENDS_INVITES, token)).decode<InviteDto>()
        api.call("friendsAdd", 400, post(ApiPaths.FRIENDS, AddFriendRequest(invite.code), token))
        val runner = register(displayName = "Ana")
        val nowhere = "00000000-0000-0000-0000-000000000000"
        api.call("peopleFind", 200, get(ApiPaths.PEOPLE, token).param("q", "ana"))
        api.call("peoplePrivacy", 200, get(ApiPaths.PEOPLE_PRIVACY, token))
        api.call("peopleChangePrivacy", 200, put(ApiPaths.PEOPLE_PRIVACY, PrivacyDto(Audience.FOLLOWERS, true), token))
        api.call("peopleFollow", 200, putAction(ApiPaths.personFollow(runner.userId), token))
        api.call("peopleFollow", 404, putAction(ApiPaths.personFollow(nowhere), token))
        api.call("peopleRequests", 200, get(ApiPaths.PEOPLE_REQUESTS, runner.accessToken))
        api.call("peopleAccept", 200, putAction(ApiPaths.peopleRequest(tokens.userId), runner.accessToken))
        api.call("peopleAccept", 404, putAction(ApiPaths.peopleRequest(tokens.userId), runner.accessToken))
        perform(putAction(ApiPaths.personFollow(tokens.userId), runner.accessToken))
        api.call("peopleDecline", 200, delete(ApiPaths.peopleRequest(runner.userId), token))
        api.call("peopleDecline", 404, delete(ApiPaths.peopleRequest(runner.userId), token))
        api.call("peoplePerson", 200, get(ApiPaths.person(runner.userId), token))
        api.call("peoplePerson", 404, get(ApiPaths.person(nowhere), token))
        api.call("peoplePhoto", 404, get(ApiPaths.personPhoto(runner.userId), token))
        api.call("friendsAwards", 200, get(ApiPaths.FRIENDS_AWARDS, token))
        val healthy = HealthRequest(
            listOf(HealthDayDto(LocalDate(2026, 5, 4), sleepSeconds = 27_000, restingHr = 50, steps = 8_000)),
            listOf(HealthActivityDto("health-1", Sport.RUNNING, kotlin.time.Clock.System.now() - 30.days, durationS = 1_800, distanceM = 5_000.0, avgHr = 150, device = "Apple Watch")),
        )
        api.call("phoneHealthTake", 200, put(ApiPaths.ME_HEALTH, healthy, token))
        api.call("phoneHealthTake", 400, put(ApiPaths.ME_HEALTH, HealthRequest(List(41) { healthy.days.single() }), token))
        api.call("phoneHealthForget", 204, delete(ApiPaths.ME_HEALTH, token))
        api.call("safetyLinkGet", 200, get(ApiPaths.SAFETY_LINK, token))
        api.call("safetyLinkHear", 404, post(ApiPaths.SAFETY_RUN, SafetyRunRequest(kotlin.time.Clock.System.now(), 500.0, 150), token))
        api.call("safetyLinkMake", 200, postAction(ApiPaths.SAFETY_LINK, token))
        api.call("safetyLinkHear", 204, post(ApiPaths.SAFETY_RUN, SafetyRunRequest(kotlin.time.Clock.System.now(), 500.0, 150), token))
        api.call("safetyLinkHear", 400, post(ApiPaths.SAFETY_RUN, SafetyRunRequest(kotlin.time.Clock.System.now(), -1.0, 150), token))
        api.call("safetyLinkDrop", 200, delete(ApiPaths.SAFETY_LINK, token))
        api.call("peopleFollowers", 200, get(ApiPaths.personFollowers(runner.userId), token))
        api.call("peopleFollowers", 404, get(ApiPaths.personFollowers(nowhere), token))
        api.call("peopleFollowing", 200, get(ApiPaths.personFollowing(runner.userId), token))
        api.call("peopleFollowing", 404, get(ApiPaths.personFollowing(nowhere), token))
        api.call("peopleRemoveFollower", 200, delete(ApiPaths.personFollower(tokens.userId), runner.accessToken))
        api.call("peopleUnfollow", 200, delete(ApiPaths.personFollow(runner.userId), token))
        api.call("peopleUnfollow", 404, delete(ApiPaths.personFollow(nowhere), token))
        val byHand = NewActivityRequest(Sport.WALKING, kotlin.time.Clock.System.now() - 30.days, 3600, 3000, 4_000.0)
        api.call("activityAdd", 201, post(ApiPaths.ACTIVITIES, byHand, token))
        api.call("activityAdd", 409, post(ApiPaths.ACTIVITIES, byHand, token))
        api.call("activityAdd", 400, post(ApiPaths.ACTIVITIES, byHand.copy(durationS = 0), token))
        api.call("crashReport", 204, post(ApiPaths.CRASHES, CrashReportRequest("ANDROID", "0.3.0", "Android 14", "Pixel 8", kotlin.time.Clock.System.now(), "IllegalStateException", "at a.b(C.kt:1)"), token))
        api.call("friendsAdd", 200, post(ApiPaths.FRIENDS, AddFriendRequest(invite.code), runner.accessToken))
        api.call("friendsRival", 200, put(ApiPaths.FRIENDS_RIVAL, RivalRequest(runner.userId), token))
        api.call("friendsRival", 404, put(ApiPaths.FRIENDS_RIVAL, RivalRequest("nobody"), token))
        api.call("friendsShare", 200, put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(true), token))
        importFit(token, FitFixtures.activity(FitFixtures.Spec(start = java.time.Instant.now())))
        val shared = perform(get(ApiPaths.FRIENDS, runner.accessToken)).decode<FriendsDto>().runs.firstOrNull()
        if (shared != null) api.call("friendsCheer", 200, put(ApiPaths.friendsCheer(shared.id), CheerRequest(true), runner.accessToken))
        api.call("friendsCheer", 404, put(ApiPaths.friendsCheer("00000000-0000-0000-0000-000000000000"), CheerRequest(true), token))
        api.call("friendsSay", 200, post(ApiPaths.friendsRunComments(shared!!.id), CommentRequest("Nice one"), runner.accessToken))
        api.call("friendsSay", 400, post(ApiPaths.friendsRunComments(shared.id), CommentRequest(" "), runner.accessToken))
        val said = perform(get(ApiPaths.FRIENDS, runner.accessToken)).decode<FriendsDto>().runs.first { it.id == shared.id }.comments.single()
        api.call("friendsUnsay", 200, delete(ApiPaths.friendsComment(said.id), token))
        api.call("friendsUnsay", 404, delete(ApiPaths.friendsComment(said.id), token))
        api.call("friendsGhost", 404, get(ApiPaths.friendsGhost(shared.id), runner.accessToken))
        perform(put(ApiPaths.FRIENDS_SHARING, RunSharingRequest(true, racing = true), token))
        val fast = perform(get(ApiPaths.FRIENDS, runner.accessToken)).decode<FriendsDto>().runs.firstOrNull { it.canRace }
        // How much of this short run is left differs by runner, as the hidden ends do: both answers are right.
        if (fast != null) get(ApiPaths.friendsGhost(fast.id), runner.accessToken).let { api.call("friendsGhost", if (perform(it).response.status == 422) 422 else 200, it) }
        api.call("friendsAskBattle", 404, post(ApiPaths.FRIENDS_BATTLES, BattleRequest("nothing"), token))
        api.call("friendsStartCrew", 400, post(ApiPaths.FRIENDS_CREW, NewCrewRequest(""), token))
        api.call("friendsStartCrew", 200, post(ApiPaths.FRIENDS_CREW, NewCrewRequest("Night owls"), token))
        val theirs = perform(post(ApiPaths.FRIENDS_CREW, NewCrewRequest("Early birds"), runner.accessToken)).decode<FriendsDto>().crew!!
        api.call("friendsAskBattle", 200, post(ApiPaths.FRIENDS_BATTLES, BattleRequest(theirs.id), token))
        val battle = perform(get(ApiPaths.FRIENDS, runner.accessToken)).decode<FriendsDto>().battles.single()
        api.call("friendsAnswerBattle", 200, put(ApiPaths.friendsBattle(battle.id), BattleAnswerRequest(true), runner.accessToken))
        api.call("friendsAnswerBattle", 404, put(ApiPaths.friendsBattle(battle.id), BattleAnswerRequest(true), runner.accessToken))
        api.call("friendsReplays", 200, get(ApiPaths.activityReplays(shared.id), token))
        api.call("friendsReplays", 404, get(ApiPaths.activityReplays(UUID.randomUUID().toString()), token))
        api.call("friendsOwnGhost", 200, get(ApiPaths.activityGhost(shared.id), token))
        api.call("friendsOwnGhost", 404, get(ApiPaths.activityGhost(UUID.randomUUID().toString()), token))
        api.call("friendsLive", 200, post(ApiPaths.FRIENDS_LIVE, LiveUpdateRequest(kotlin.time.Clock.System.now(), 500.0, 150), token))
        api.call("friendsLive", 400, post(ApiPaths.FRIENDS_LIVE, LiveUpdateRequest(kotlin.time.Clock.System.now(), -1.0, 150), token))
        api.call("friendsShout", 200, post(ApiPaths.friendsLiveCheers(tokens.userId), LiveCheerRequest(LiveCheer.GO), runner.accessToken))
        api.call("friendsShout", 404, post(ApiPaths.friendsLiveCheers(runner.userId), LiveCheerRequest(LiveCheer.GO), token))
        api.call("friendsStartRelay", 409, post(ApiPaths.FRIENDS_RELAY, RelayRequest(5_000), token))
        perform(put(ApiPaths.FRIENDS_CREW, CrewRequest(theirs.id), token))
        api.call("friendsStartRelay", 200, post(ApiPaths.FRIENDS_RELAY, RelayRequest(5_000), token))
        api.call("friendsStartRelay", 400, post(ApiPaths.FRIENDS_RELAY, RelayRequest(5), token))
        api.call("friendsStopRelay", 200, delete(ApiPaths.FRIENDS_RELAY, token))
        api.call("friendsStopRelay", 404, delete(ApiPaths.FRIENDS_RELAY, token))
        val tomorrow = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.UTC).date.plus(DatePeriod(days = 2))
        api.call("friendsAskBet", 200, post(ApiPaths.FRIENDS_BETS, BetRequest(runner.userId, 10_000, tomorrow), token))
        api.call("friendsAskBet", 400, post(ApiPaths.FRIENDS_BETS, BetRequest(runner.userId, 1, tomorrow), token))
        val bet = perform(get(ApiPaths.FRIENDS, runner.accessToken)).decode<FriendsDto>().bets.single()
        api.call("friendsAnswerBet", 200, put(ApiPaths.friendsBet(bet.id), BetAnswerRequest(true), runner.accessToken))
        api.call("friendsAnswerBet", 404, put(ApiPaths.friendsBet(bet.id), BetAnswerRequest(true), runner.accessToken))
        api.call("townPlayAll", 200, get(ApiPaths.STREETS_PLAY, token))
        api.call("townPlayPick", 404, post(ApiPaths.STREET_SEGMENTS, SegmentRequest("nothing", 0, 300), token))
        api.call("townPlayDrop", 404, delete(ApiPaths.streetSegment(UUID.randomUUID().toString()), token))
        api.call("plusPlus", 200, get(ApiPaths.ME_PLUS, token))
        api.call("plusBought", 422, post(ApiPaths.ME_PLUS, PlusPurchaseRequest(PlusStore.APPLE, "nothing"), token))
        api.call("plusBought", 503, post(ApiPaths.ME_PLUS, PlusPurchaseRequest(PlusStore.GOOGLE, "nothing"), token))
        api.call("plusGive", 409, post(ApiPaths.ME_PLUS_GIFTS, PlusGiftRequest("nobody"), token))
        api.call("newsNews", 200, get(ApiPaths.NEWS, token))
        api.call("friendsShareBirthday", 200, put(ApiPaths.FRIENDS_BIRTHDAY, BirthdaySharingRequest(true), token))
        api.call("friendsWish", 404, postAction(ApiPaths.friendsWish("00000000-0000-0000-0000-000000000000"), token))
        api.call("friendsSeason", 200, get(ApiPaths.FRIENDS_SEASON, token))
        api.call("friendsCrew", 200, put(ApiPaths.FRIENDS_CREW, CrewRequest(null), token))
        api.call("friendsCrew", 404, put(ApiPaths.FRIENDS_CREW, CrewRequest("nothing"), token))
        api.call("accountAgree", 200, put(ApiPaths.ME_TERMS, AgreeRequest(Terms.VERSION), token))
        api.call("accountAgree", 400, put(ApiPaths.ME_TERMS, AgreeRequest(0), token))
        api.call("safetyReport", 204, post(ApiPaths.SAFETY_REPORTS, ReportRequest(runner.userId, reason = ReportReason.SPAM), token))
        api.call("safetyReport", 404, post(ApiPaths.SAFETY_REPORTS, ReportRequest("nobody", reason = ReportReason.SPAM), token))
        val nobody = register(displayName = "Nobody").userId
        api.call("safetyBlock", 200, post(ApiPaths.SAFETY_BLOCKS, BlockRequest(nobody), token))
        api.call("safetyBlock", 404, post(ApiPaths.SAFETY_BLOCKS, BlockRequest("nobody"), token))
        api.call("safetyBlocked", 200, get(ApiPaths.SAFETY_BLOCKS, token))
        api.call("safetyUnblock", 200, delete(ApiPaths.safetyBlock(nobody), token))
        api.call("adminOverview", 403, get(AdminPaths.OVERVIEW, token))
        jdbc.sql("update user_account set role = 'ADMIN' where id = :u").param("u", UUID.fromString(tokens.userId)).update()
        api.call("adminOverview", 200, get(AdminPaths.OVERVIEW, token))
        api.call("adminPeople", 200, get(AdminPaths.PEOPLE, token).param("q", "nobody"))
        api.call("adminChange", 200, post("${AdminPaths.PEOPLE}/$nobody", AdminPersonRequest(PersonAction.SIGN_OUT), token))
        api.call("adminChange", 409, post("${AdminPaths.PEOPLE}/$nobody", AdminPersonRequest(PersonAction.MAKE_ADMIN), token))
        api.call("adminPerson", 200, get("${AdminPaths.PEOPLE}/${runner.userId}", token))
        api.call("adminPerson", 404, get("${AdminPaths.PEOPLE}/${UUID.randomUUID()}", token))
        api.call("adminExport", 200, postAction(AdminPaths.EXPORT, token))
        api.call("adminNumbers", 200, get(AdminPaths.NUMBERS, token).param("days", "7"))
        api.call("adminServer", 200, get(AdminPaths.SERVER, token))
        api.call("adminCrashes", 200, get(AdminPaths.CRASHES, token))
        api.call("adminLog", 200, get(AdminPaths.LOG, token))
        api.call("adminCrews", 200, get(AdminPaths.CREWS, token))
        val crew = UUID.randomUUID()
        jdbc.sql("insert into crew (id, name, created_at) values (:c, 'A crew', now())").param("c", crew).update()
        api.call("adminChangeCrew", 200, post("${AdminPaths.CREWS}/$crew", AdminCrewRequest(CrewAction.CLOSE), token))
        api.call("adminChangeCrew", 404, post("${AdminPaths.CREWS}/$crew", AdminCrewRequest(CrewAction.CLOSE), token))
        val report = api.call("adminReports", 200, get(AdminPaths.REPORTS, token)).decode<List<AdminReportDto>>().first { it.person == runner.userId }
        api.call("adminSettle", 200, post("${AdminPaths.REPORTS}/${report.id}", AdminReportRequest(ReportAction.KEEP), token))
        api.call("adminSettle", 404, post("${AdminPaths.REPORTS}/${report.id}", AdminReportRequest(ReportAction.KEEP), token))
        api.call("adminOnline", 200, get(AdminPaths.ONLINE, token))
        api.call("adminTell", 200, put(AdminPaths.MESSAGE, AdminMessageRequest("Hello"), token))
        api.call("adminTell", 400, put(AdminPaths.MESSAGE, AdminMessageRequest(" "), token))
        api.call("adminUntell", 200, delete(AdminPaths.MESSAGE, token))
        api.call("adminTurn", 200, put(AdminPaths.SWITCHES, AdminSwitchRequest(Switch.PLUS_REQUIRED, false), token))
        api.call("adminTurn", 409, put(AdminPaths.SWITCHES, AdminSwitchRequest(Switch.OPEN_SIGN_UP, true), token))
        jdbc.sql("delete from server_switch").update()
        jdbc.sql("update user_account set role = 'USER' where id = :u").param("u", UUID.fromString(tokens.userId)).update()
        api.call("friendsRemove", 200, delete(ApiPaths.friend(runner.userId), token))
        api.call("friendsRemove", 404, delete(ApiPaths.friend(runner.userId), token))
        api.call("mapTile", 404, get("${ApiPaths.MAP}/15/0/0.pbf"))
        api.call("mapStreets", 404, get("${ApiPaths.MAP_STREETS}/15/0/0.pbf"))
        api.call("weatherForecast", 503, get(ApiPaths.WEATHER, token).param("lat", "44.8").param("lng", "20.5").param("zone", "Europe/Belgrade"))
        api.call("weatherForecast", 400, get(ApiPaths.WEATHER, token).param("lat", "144").param("lng", "20.5").param("zone", "Europe/Belgrade"))
        api.call("mapLetters", 302, get("${ApiPaths.MAP}/fonts/Noto Sans Regular/0-255.pbf"))
        api.call("streetsRoutes", 200, get(ApiPaths.STREET_ROUTES, token).param("meters", "8000"))
        api.call("streetsRoutes", 200, get(ApiPaths.STREET_ROUTES, token).param("area", "0_0"))
        api.call("streetsRoutes", 400, get(ApiPaths.STREET_ROUTES, token).param("meters", "1"))
        val town = cities.nearest(44.8, 20.45).id
        jdbc.sql("insert into town_streets (city_id, next_try) values (:c, now()) on conflict do nothing").param("c", town).update()
        jdbc.sql("""update town_streets set streets = '[{"name":"Long street","line":"${ActivityMetrics.encodePolyline(listOf(44.8 to 20.45, 44.846 to 20.45))}"}]', fetched_at = now() where city_id = :c""").param("c", town).update()
        api.call("streetsOne", 200, get(ApiPaths.STREET, token).param("name", "Long street"))
        api.call("streetsOne", 404, get(ApiPaths.STREET, token).param("name", "Nowhere"))
        jdbc.sql("delete from town_streets where city_id = :c").param("c", town).update()
        api.call("streetsRun", 200, get(ApiPaths.runStreets(id), token))
        api.call("streetsRun", 404, get(ApiPaths.runStreets(UUID.randomUUID().toString()), token))
        // Shoes: one added (the default), changed, put on the run and taken off, then deleted.
        val shoe = api.call("shoeAdd", 201, post(ApiPaths.ME_SHOES, NewShoeRequest("Pegasus 41", 120_000.0), token)).decode<ShoeDto>()
        api.call("shoeAdd", 400, post(ApiPaths.ME_SHOES, NewShoeRequest(" "), token))
        api.call("shoeAll", 200, get(ApiPaths.ME_SHOES, token))
        api.call("shoeAll", 401, get(ApiPaths.ME_SHOES))
        api.call("shoeChange", 200, patch(ApiPaths.shoe(shoe.id), ShoeChangeRequest(name = "Pegasus 41 (blue)"), token))
        api.call("shoeChange", 400, patch(ApiPaths.shoe(shoe.id), ShoeChangeRequest(isDefault = false), token))
        api.call("shoeSetOnActivity", 200, put(ApiPaths.activityShoe(id), ActivityShoeDto(shoe.id), token))
        api.call("activityDetail", 200, get(ApiPaths.activity(id), token))
        api.call("shoeSetOnActivity", 200, put(ApiPaths.activityShoe(id), ActivityShoeDto(), token))
        api.call("shoeSetOnActivity", 404, put(ApiPaths.activityShoe(UUID.randomUUID().toString()), ActivityShoeDto(shoe.id), token))
        api.call("shoeDelete", 204, MockMvcRequestBuilders.delete(ApiPaths.shoe(shoe.id)).header("Authorization", "Bearer $token"))
        api.call("shoeDelete", 404, MockMvcRequestBuilders.delete(ApiPaths.shoe(shoe.id)).header("Authorization", "Bearer $token"))
        api.call("activityChange", 200, put(ApiPaths.activity(id), ActivityChangeRequest("Around the lake", "Windy"), token))
        api.call("activityChange", 400, put(ApiPaths.activity(id), ActivityChangeRequest(" "), token))
        fun runPhoto(bytes: ByteArray) = MockMvcRequestBuilders.multipart(ApiPaths.activityPhotos(id))
            .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "photo.jpg", "image/jpeg", bytes)).header("Authorization", "Bearer $token")
        api.call("activityAddPhoto", 400, runPhoto("not a picture".toByteArray()))
        val picture = api.call("activityAddPhoto", 200, runPhoto(testJpeg())).decode<ActivitySummaryDto>().photos.single()
        api.call("activityPhoto", 200, get(ApiPaths.activityPhoto(id, picture), token))
        api.call("activityRemovePhoto", 200, MockMvcRequestBuilders.delete(ApiPaths.activityPhoto(id, picture)).header("Authorization", "Bearer $token"))
        api.call("activityPhoto", 404, get(ApiPaths.activityPhoto(id, picture), token))
        api.call("activityDelete", 204, MockMvcRequestBuilders.delete(ApiPaths.activity(id)).header("Authorization", "Bearer $token"))

        // Garmin, on a server without its key: GarminConnectionTest covers a configured one.
        api.call("integrationList", 200, get(ApiPaths.INTEGRATIONS, token))
        api.call("integrationList", 401, get(ApiPaths.INTEGRATIONS))
        api.call("integrationConnectGarmin", 503, postAction(ApiPaths.GARMIN_CONNECT, token))
        api.call("integrationSetGarminKey", 503, post(ApiPaths.GARMIN_KEY, GarminKeyRequest("test-garmin-key"), token))
        api.call("integrationSyncGarmin", 200, postAction(ApiPaths.GARMIN_SYNC, token))
        api.call("integrationGarminCallback", 302, get(ApiPaths.GARMIN_CALLBACK).param("state", "unknown").param("code", "x"))
        api.call("integrationDisconnectGarmin", 204, MockMvcRequestBuilders.delete(ApiPaths.INTEGRATION_GARMIN).header("Authorization", "Bearer $token"))

        // intervals.icu, on a server that can't keep a key: IntervalsTest covers one that can.
        api.call("intervalsStatus", 200, get(ApiPaths.INTEGRATION_INTERVALS, token))
        api.call("intervalsStatus", 401, get(ApiPaths.INTEGRATION_INTERVALS))
        api.call("intervalsConnect", 503, post(ApiPaths.INTERVALS_CONNECT, ConnectIntervalsRequest("test-intervals-key-0123456789"), token))
        val nothing = "00000000-0000-7000-8000-000000000000"
        api.call("intervalsCheck", 200, postAction(ApiPaths.INTERVALS_CHECK, token))
        api.call("intervalsSendPlan", 409, putAction(ApiPaths.intervalsPlan(nothing), token))
        api.call("intervalsTakeOffPlan", 409, delete(ApiPaths.intervalsPlan(nothing), token))
        api.call("intervalsSendWorkout", 409, putAction(ApiPaths.intervalsWorkout(nothing), token))
        api.call("intervalsTakeOffWorkout", 409, delete(ApiPaths.intervalsWorkout(nothing), token))
        api.call("intervalsDisconnect", 204, MockMvcRequestBuilders.delete(ApiPaths.INTEGRATION_INTERVALS).header("Authorization", "Bearer $token"))

        // Push, on a server without its keys: PushTest covers one with them.
        api.call("pushDeviceRegister", 204, put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, "fcm:APA91bH-0123456789abcdef"), token))
        api.call("pushDeviceRegister", 400, put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, "not hex"), token))
        api.call("pushDeviceRegister", 401, put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, "a1".repeat(32))))

        fun photo(bytes: ByteArray) = MockMvcRequestBuilders.multipart(ApiPaths.ME_PHOTO)
            .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "photo.jpg", "image/jpeg", bytes)).header("Authorization", "Bearer $token")
        api.call("photoGet", 404, get(ApiPaths.ME_PHOTO, token))
        api.call("photoSet", 400, photo("not a picture".toByteArray()))
        api.call("photoSet", 204, photo(testJpeg()))
        api.call("photoGet", 200, get(ApiPaths.ME_PHOTO, token))
        api.call("photoRemove", 204, MockMvcRequestBuilders.delete(ApiPaths.ME_PHOTO).header("Authorization", "Bearer $token"))
        api.call("accountUpdate", 200, put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest("+383 44 123 456"), token))
        api.call("accountUpdate", 400, put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest("none"), token))
        api.call("accountGet", 200, get(ApiPaths.ME_ACCOUNT, token))
        api.call("accountGet", 401, get(ApiPaths.ME_ACCOUNT))
        api.call("accountChangePassword", 403, post(ApiPaths.ME_PASSWORD, ChangePasswordRequest("not-the-password", password), token))
        api.call("accountChangePassword", 204, post(ApiPaths.ME_PASSWORD, ChangePasswordRequest(password, password, tokens.refreshToken), token))

        // Errors have the documented shape too.
        api.call("activityList", 401, get(ApiPaths.ACTIVITIES))
        api.call("syncChanges", 400, get(ApiPaths.SYNC_CHANGES, token).param("limit", "0"))

        // Another sign-in: this one is still needed, and signing out ends its access token too.
        val elsewhere = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).decode<TokenResponse>()
        api.call("authLogout", 204, post(ApiPaths.AUTH_LOGOUT, LogoutRequest(elsewhere.refreshToken)))

        // Last, as it ends the account: its access token still verifies until it expires, but finds nothing.
        api.call("accountExport", 200, get(ApiPaths.ME_EXPORT, token))
        api.call("accountExport", 401, get(ApiPaths.ME_EXPORT))
        api.call("accountDelete", 403, post(ApiPaths.ME_DELETE, DeleteAccountRequest("not-the-password"), token))
        api.call("accountDelete", 204, post(ApiPaths.ME_DELETE, DeleteAccountRequest(password), token))
        api.call("accountDelete", 404, post(ApiPaths.ME_DELETE, DeleteAccountRequest(password), token))
        api.call("accountExport", 404, get(ApiPaths.ME_EXPORT, token))

        assertEquals(api.operations.keys, api.exercised, "Every operation in the document is exercised here")
    }

    private inner class Conformance {
        val operations: Map<String, Triple<String, String, JsonObject>> =
            document.getValue("paths").jsonObject.flatMap { (path, item) ->
                item.jsonObject.map { (method, op) ->
                    op.jsonObject.getValue("operationId").jsonPrimitive.content to Triple(path, method, op.jsonObject)
                }
            }.toMap()
        val exercised = mutableSetOf<String>()
        private val schemas = SchemaCheck(document)

        fun call(id: String, status: Int, request: RequestBuilder): MvcResult {
            val (path, method, operation) = operations[id] ?: fail("The document has no operation $id")
            val result = perform(request)
            val sent = result.request
            val received = result.response
            assertEquals(method.uppercase(), sent.method, id)
            val uri = sent.requestURI ?: fail("$id: no request URI")
            assertTrue(PathPatternParser.defaultInstance.parse(path).matches(PathContainer.parsePath(uri)), "$id: $uri is not $path")
            val body = received.getContentAsString(Charsets.UTF_8)
            assertEquals(status, received.status, "$id: $body")

            if (sent.contentType?.substringBefore(';') == "application/json") {
                val schema = operation.at("requestBody", "content", "application/json", "schema")
                check("$id request", String(sent.contentAsByteArray ?: ByteArray(0), Charsets.UTF_8), schema)
            }

            val responses = operation.getValue("responses").jsonObject
            val documented = (responses[status.toString()] ?: responses["default"].takeIf { status >= 400 })
                ?.jsonObject?.let(::resolve) ?: fail("$id: status $status is not in the document")
            val content = documented["content"]?.jsonObject
            if (content == null) {
                assertEquals("", body, "$id: the document says $status has no body")
            } else {
                val type = received.contentType?.substringBefore(';')
                val schema = type?.let { content[it] }?.jsonObject?.getValue("schema")?.jsonObject
                    ?: fail("$id: $status is documented as ${content.keys}, got $type")
                if (schema["contentMediaType"] != null) {
                    assertTrue(received.contentAsByteArray.isNotEmpty(), "$id: an empty file")
                } else {
                    check("$id $status response", body, schema)
                }
            }
            documented["headers"]?.jsonObject?.keys?.forEach { assertNotNull(received.getHeader(it), "$id: header $it is documented") }

            exercised += id
            return result
        }

        private fun check(what: String, json: String, schema: JsonObject) {
            val errors = schemas.errors(Json.parseToJsonElement(json), schema)
            assertTrue(errors.isEmpty(), "$what does not match the document:\n${errors.joinToString("\n")}\n$json")
        }

        private fun resolve(response: JsonObject): JsonObject = response["\$ref"]?.jsonPrimitive?.content
            ?.let { ref -> document.at(*ref.removePrefix("#/").split('/').toTypedArray()) } ?: response

        private fun JsonObject.at(vararg keys: String): JsonObject =
            keys.fold(this) { node, key -> node[key]?.jsonObject ?: fail("Missing ${keys.joinToString("/")}") }
    }

    private fun firstDifference(committed: String, generated: String): String {
        val a = committed.lines()
        val b = generated.lines()
        val line = (0 until maxOf(a.size, b.size)).firstOrNull { a.getOrNull(it) != b.getOrNull(it) } ?: return ""
        return "(line ${line + 1}: committed `${a.getOrNull(line)?.trim()}`, generated `${b.getOrNull(line)?.trim()}`)"
    }

    private companion object {
        val Pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }
    }
}
