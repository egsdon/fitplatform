package io.fitplatform.backend.openapi

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.patch
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.put
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.RecentResultDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.WorkoutRole
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutStep
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.server.PathContainer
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
        api.call("planPause", 200, postAction(ApiPaths.planPause(planId), token))
        api.call("planResume", 200, postAction(ApiPaths.planResume(planId), token))
        api.call("planDelete", 204, delete(ApiPaths.plan(planId), token))
        api.call("planApprove", 409, postAction(ApiPaths.planApprove(planId), token))
        api.call("calendarGet", 400, get(ApiPaths.CALENDAR, token))
        api.call("activityDelete", 204, MockMvcRequestBuilders.delete(ApiPaths.activity(id)).header("Authorization", "Bearer $token"))

        // Errors have the documented shape too.
        api.call("activityList", 401, get(ApiPaths.ACTIVITIES))
        api.call("syncChanges", 400, get(ApiPaths.SYNC_CHANGES, token).param("limit", "0"))

        api.call("authLogout", 204, post(ApiPaths.AUTH_LOGOUT, LogoutRequest(tokens.refreshToken)))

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
                check("$id $status response", body, schema)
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
