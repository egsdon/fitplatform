package io.fitplatform.backend.integration

import com.garmin.fit.Decode
import com.garmin.fit.FitDecoder
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.integration.intervals.IntervalsProperties
import io.fitplatform.backend.integration.intervals.IntervalsRepository
import io.fitplatform.backend.integration.intervals.IntervalsService
import io.fitplatform.backend.patch
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.putAction
import io.fitplatform.backend.training.PlanRepository
import io.fitplatform.backend.training.TrainingSupport
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.integration.ConnectIntervalsRequest
import io.fitplatform.contracts.api.integration.IntervalsDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.CreateScheduledWorkoutRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import io.fitplatform.contracts.api.plan.UpdateScheduledWorkoutRequest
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/**
 * Planned workouts to intervals.icu, against a stand-in that answers as its API documentation says: basic
 * authentication with user `API_KEY`, the bulk endpoint that creates or updates by `external_id`, and bulk delete by
 * id or `external_id`.
 */
class IntervalsTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var garminHealth: io.fitplatform.backend.integration.garmin.GarminHealthRepository
    @Autowired private lateinit var service: IntervalsService
    @Autowired private lateinit var props: IntervalsProperties
    @Autowired private lateinit var security: SecurityProperties
    @Autowired private lateinit var repo: IntervalsRepository
    @Autowired private lateinit var plans: PlanRepository
    @Autowired private lateinit var support: TrainingSupport

    private class TestClock(var at: Instant = Instant.now()) : Clock() {
        override fun instant(): Instant = at
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        fun forward(minutes: Long) { at = at.plusSeconds(minutes * 60) }
    }

    private lateinit var me: TokenResponse
    private val token get() = me.accessToken
    private val tomorrow get() = kotlin.time.Clock.System.todayIn(TimeZone.of(ZONE)).plus(1, DateTimeUnit.DAY)

    @BeforeEach
    fun fresh() {
        icu.reset()
        me = register(timezone = ZONE)
    }

    @Test
    fun `before connecting there is nothing, and only for someone signed in`() {
        assertEquals(401, perform(get(ApiPaths.INTEGRATION_INTERVALS)).response.status)
        assertEquals(IntervalsDto(available = true, connected = false), status())
    }

    @Test
    fun `a wrong key isn't kept`() {
        val problem = perform(post(ApiPaths.INTERVALS_CONNECT, ConnectIntervalsRequest("not-the-key"), token)).problem(400)
        assertEquals(ErrorCodes.INTERVALS_KEY_REFUSED, problem.code)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(post(ApiPaths.INTERVALS_CONNECT, ConnectIntervalsRequest("two words"), token)).problem(400).code)
        assertFalse(status().connected)
        assertEquals(0, mine())
    }

    @Test
    fun `connecting sends nothing, a chosen workout goes as a watch file, and the key stays on the server, encrypted`() {
        val run = workout(tomorrow, run("Easy 40"))
        val later = workout(tomorrow.plus(6, DateTimeUnit.DAY), run("Long run"))
        workout(tomorrow.plus(3, DateTimeUnit.DAY), run("Kept here"))

        val before = connect(" $KEY\n")
        assertTrue(before.connected)
        assertEquals("Robin Runner", before.athleteName)
        assertEquals(0, before.upcoming)
        newService().runDue()
        assertTrue(icu.events.isEmpty(), "nothing goes by itself")

        send(run)
        val connected = send(later)
        assertEquals(listOf(run.id, later.id), connected.workouts)
        assertEquals(2, connected.upcoming)
        assertNotNull(connected.lastSentAt)
        assertNull(connected.lastError)
        assertEquals(listOf("Basic " + Base64.getEncoder().encodeToString("API_KEY:$KEY".toByteArray())), icu.auth.distinct())

        val sent = icu.events.getValue(run.id)
        assertEquals("WORKOUT", sent.string("category"))
        assertEquals("${tomorrow}T00:00:00", sent.string("start_date_local"))
        assertEquals("Easy 40", sent.string("name"))
        assertEquals("Run", sent.string("type"))
        assertTrue(sent.string("filename")!!.endsWith(".fit"))
        val fit = Base64.getDecoder().decode(sent.string("file_contents_base64"))
        assertTrue(Decode().isFileFit(fit.inputStream()), "a FIT file")
        val messages = FitDecoder().decode(fit.inputStream())
        assertEquals("Easy 40", messages.workoutMesgs.single().wktName)
        assertEquals(setOf(run.id, later.id), icu.events.keys)

        val stored = jdbc.sql("select api_key_enc from intervals_connection where user_id = :u").param("u", UUID.fromString(me.userId))
            .query(ByteArray::class.java).single()
        assertFalse(String(stored, Charsets.ISO_8859_1).contains(KEY), "not in the clear")
        assertFalse(perform(get(ApiPaths.INTEGRATION_INTERVALS, token)).response.contentAsString.contains(KEY))
    }

    @Test
    fun `changes go out on the next check, and only what changed`() {
        val run = workout(tomorrow, run("Easy 40"))
        connect(KEY)
        send(run)
        val sync = newService()
        val calls = icu.bulkCalls.get()

        sync.runDue()
        assertEquals(calls, icu.bulkCalls.get(), "nothing changed, nothing sent")

        val moved = perform(
            patch(ApiPaths.scheduledWorkout(run.id), UpdateScheduledWorkoutRequest(scheduledOn = tomorrow.plus(2, DateTimeUnit.DAY)), token)
                .header("If-Match", "\"${run.version}\""),
        ).decode<ScheduledWorkoutDto>()
        sync.runDue()
        assertEquals(calls + 1, icu.bulkCalls.get())
        assertEquals(1, icu.events.size, "the same event, updated")
        assertEquals("${moved.scheduledOn}T00:00:00", icu.events.getValue(run.id).string("start_date_local"))

        // Skipped: taken off. Planned again: back on.
        perform(postAction(ApiPaths.scheduledWorkoutSkip(run.id), token))
        sync.runDue()
        assertTrue(icu.events.isEmpty())
        perform(postAction(ApiPaths.scheduledWorkoutUnskip(run.id), token))
        sync.runDue()
        assertEquals(setOf(run.id), icu.events.keys)

        // Deleted: taken off, by intervals.icu's own id.
        perform(delete(ApiPaths.scheduledWorkout(run.id), token))
        sync.runDue()
        assertTrue(icu.events.isEmpty())
        assertTrue(icu.deletedById.isNotEmpty())
        assertEquals(0, status().upcoming)
    }

    @Test
    fun `a workout a watch can't take isn't sent, and is counted`() {
        val swim = WorkoutDefinition(
            sport = Sport.SWIMMING, name = "Swim",
            steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(600), StepTarget.HeartRateZone(2))),
        )
        val cant = workout(tomorrow, swim)
        val run = workout(tomorrow, run("Easy 40"))
        connect(KEY)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(putAction(ApiPaths.intervalsWorkout(cant.id), token)).problem(400).code)
        // One that was changed into something a watch can't take after it was chosen.
        val changed = workout(tomorrow, run("Then a swim"))
        send(changed)
        perform(patch(ApiPaths.scheduledWorkout(changed.id), UpdateScheduledWorkoutRequest(definition = swim), token).header("If-Match", "\"${changed.version}\""))
        val connected = send(run)
        assertEquals(setOf(run.id), icu.events.keys)
        assertEquals(1, connected.upcoming)
        assertEquals(1, connected.notSendable)
    }

    @Test
    fun `when intervals_icu asks to wait, it waits, then sends`() {
        connect(KEY)
        val clock = TestClock()
        val sync = newService(clock)
        icu.bulkStatus = 429
        icu.retryAfter = "300"
        val run = workout(tomorrow, run("Easy 40"))
        send(run)
        val waiting = status()
        assertContains(waiting.lastError!!, "wait")
        assertTrue(waiting.connected)

        icu.bulkStatus = 200
        val calls = icu.bulkCalls.get()
        clock.forward(2)
        sync.runDue()
        assertEquals(calls, icu.bulkCalls.get(), "not before the time it asked for")
        clock.forward(4)
        sync.runDue()
        assertEquals(setOf(run.id), icu.events.keys)
        assertNull(status().lastError)
    }

    @Test
    fun `a key intervals_icu stops accepting stops the sending until a new one is given`() {
        connect(KEY)
        val run = workout(tomorrow, run("Easy 40"))
        icu.key = "a-new-key-0123456789"
        send(run)
        val sync = newService()
        sync.runDue()
        val refused = status()
        assertTrue(refused.keyRefused)
        assertFalse(refused.connected)
        assertEquals(IntervalsService.KEY_REFUSED_TEXT, refused.lastError)
        val calls = icu.auth.size
        sync.runDue()
        assertEquals(calls, icu.auth.size, "not asked again")

        val again = connect("a-new-key-0123456789")
        assertTrue(again.connected)
        assertEquals(1, again.upcoming)
    }

    @Test
    fun `disconnecting takes the coming workouts off and forgets the key`() {
        val run = workout(tomorrow, run("Easy 40"))
        connect(KEY)
        send(run)
        assertEquals(1, icu.events.size)
        assertEquals(204, perform(delete(ApiPaths.INTEGRATION_INTERVALS, token)).response.status)
        assertTrue(icu.events.isEmpty())
        assertEquals(IntervalsDto(available = true, connected = false), status())
        assertEquals(0, mine())
        assertEquals(409, perform(putAction(ApiPaths.intervalsWorkout(run.id), token)).response.status, "connect first")
        assertEquals(0, connect(KEY).upcoming, "connecting again starts with nothing sent")
    }

    @Test
    fun `a chosen plan goes with what changes in it, and is taken off as a whole`() {
        val draft = perform(
            post(ApiPaths.PLAN_DRAFTS, CreatePlanDraftRequest(TrainingGoal.GENERAL_FITNESS, weeks = 6, startDate = tomorrow, runDaysPerWeek = 3, currentWeeklySeconds = 7200, longestRecentRunSeconds = 3000), token),
        ).decode<PlanDto>()
        val plan = perform(postAction(ApiPaths.planApprove(draft.summary.id), token)).decode<PlanDto>()
        val own = workout(tomorrow, run("My own"))
        connect(KEY)
        val workouts = plan.weeks.flatMap { it.workouts }

        val sent = perform(putAction(ApiPaths.intervalsPlan(plan.summary.id), token)).decode<IntervalsDto>()
        assertEquals(listOf(plan.summary.id), sent.plans)
        assertEquals(workouts.map { it.id }.toSet(), icu.events.keys)
        assertFalse(icu.events.containsKey(own.id), "not of the plan, and not chosen")

        perform(postAction(ApiPaths.scheduledWorkoutSkip(workouts.first().id), token))
        newService().runDue()
        assertEquals(workouts.size - 1, icu.events.size)

        val off = perform(delete(ApiPaths.intervalsPlan(plan.summary.id), token)).decode<IntervalsDto>()
        assertTrue(off.plans.isEmpty())
        assertTrue(icu.events.isEmpty())
        assertEquals(0, off.upcoming)

        // Someone else's plan can't be sent.
        val other = register(timezone = ZONE)
        perform(post(ApiPaths.INTERVALS_CONNECT, ConnectIntervalsRequest(KEY), other.accessToken))
        assertEquals(404, perform(putAction(ApiPaths.intervalsPlan(plan.summary.id), other.accessToken)).response.status)
    }

    @Test
    fun `it says when intervals_icu keeps workouts from Garmin, and sends the near ones anew once it doesn't`() {
        icu.uploads = false
        assertEquals(false, connect(KEY).garminUpload)
        val near = workout(tomorrow, run("Easy 40"))
        val far = workout(tomorrow.plus(20, DateTimeUnit.DAY), run("Long run"))
        send(near)
        send(far)
        val first = icu.ids.toMap()

        icu.uploads = true
        val checked = perform(postAction(ApiPaths.INTERVALS_CHECK, token)).decode<IntervalsDto>()
        assertEquals(true, checked.garminUpload)
        assertEquals(2, checked.upcoming)
        assertEquals(setOf(near.id, far.id), icu.events.keys)
        assertTrue(icu.ids[near.id] != first[near.id], "made anew")
        assertEquals(first[far.id], icu.ids[far.id], "left as it was")

        val again = icu.bulkCalls.get()
        perform(postAction(ApiPaths.INTERVALS_CHECK, token))
        assertEquals(again, icu.bulkCalls.get(), "once")
    }

    @Test
    fun `deleting the account deletes the connection`() {
        connect(KEY)
        jdbc.sql("delete from user_account where id = :u").param("u", UUID.fromString(me.userId)).update()
        assertEquals(0, mine())
    }

    private fun newService(clock: Clock = Clock.systemUTC()) = IntervalsService(props, security, repo, plans, support, garminHealth, clock)

    private fun status() = perform(get(ApiPaths.INTEGRATION_INTERVALS, token)).decode<IntervalsDto>()

    private fun connect(key: String): IntervalsDto {
        val res = perform(post(ApiPaths.INTERVALS_CONNECT, ConnectIntervalsRequest(key), token))
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun send(w: ScheduledWorkoutDto): IntervalsDto {
        val res = perform(putAction(ApiPaths.intervalsWorkout(w.id), token))
        assertEquals(200, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    private fun workout(on: LocalDate, definition: WorkoutDefinition): ScheduledWorkoutDto {
        val res = perform(post(ApiPaths.SCHEDULED_WORKOUTS, CreateScheduledWorkoutRequest(on, definition), token))
        assertEquals(201, res.response.status, res.response.contentAsString)
        return res.decode()
    }

    /** This test's account's connections. */
    private fun mine() = jdbc.sql("select count(*) from intervals_connection where user_id = :u").param("u", UUID.fromString(me.userId))
        .query(Int::class.java).single()

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content

    /** intervals.icu's calendar for one account, as far as this app uses it. */
    private class FakeIntervals {
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/v1/athlete/0") { ex -> runCatching { handle(ex) }.onFailure { ex.sendResponseHeaders(500, -1) }; ex.close() }
            start()
        }

        @Volatile var key = KEY
        @Volatile var bulkStatus = 200
        @Volatile var retryAfter: String? = null
        @Volatile var uploads: Boolean? = null
        val auth = ConcurrentLinkedDeque<String>()
        val events = ConcurrentHashMap<String, JsonObject>()
        val ids = ConcurrentHashMap<String, Long>()
        val deletedById = ConcurrentLinkedDeque<Long>()
        val bulkCalls = AtomicLong()
        private val nextId = AtomicLong(1000)

        fun reset() {
            key = KEY; bulkStatus = 200; retryAfter = null; uploads = null
            auth.clear(); events.clear(); ids.clear(); deletedById.clear(); bulkCalls.set(0)
        }

        private fun handle(ex: HttpExchange) {
            val header = ex.requestHeaders.getFirst("Authorization").orEmpty()
            auth.add(header)
            if (header != "Basic " + Base64.getEncoder().encodeToString("API_KEY:$key".toByteArray())) return answer(ex, 401, "{}")
            val path = ex.requestURI.path
            when {
                ex.requestMethod == "GET" && path == "/api/v1/athlete/0" ->
                    answer(ex, 200, """{"id":"i4242","name":"Robin Runner","icu_garmin_upload_workouts":$uploads,"sportSettings":[]}""")
                ex.requestMethod == "POST" && path == "/api/v1/athlete/0/events/bulk" -> {
                    bulkCalls.incrementAndGet()
                    if (bulkStatus != 200) {
                        retryAfter?.let { ex.responseHeaders.add("Retry-After", it) }
                        return answer(ex, bulkStatus, "{}")
                    }
                    require(ex.requestURI.query.orEmpty().contains("upsert=true"))
                    val saved = Json.parseToJsonElement(ex.requestBody.readAllBytes().decodeToString()).jsonArray.map { e ->
                        val o = e.jsonObject
                        val external = o.getValue("external_id").jsonPrimitive.content
                        events[external] = o
                        val id = ids.computeIfAbsent(external) { nextId.incrementAndGet() }
                        buildJsonObject { put("id", id); put("external_id", external); put("category", "WORKOUT") }
                    }
                    answer(ex, 200, JsonArray(saved).toString())
                }
                ex.requestMethod == "PUT" && path == "/api/v1/athlete/0/events/bulk-delete" -> {
                    Json.parseToJsonElement(ex.requestBody.readAllBytes().decodeToString()).jsonArray.forEach { e ->
                        val o = e.jsonObject
                        val id = o["id"]?.jsonPrimitive?.longOrNull
                        val external = o["external_id"]?.jsonPrimitive?.content
                            ?: ids.entries.firstOrNull { it.value == id }?.key
                        if (id != null) deletedById.add(id)
                        external?.let { events.remove(it); ids.remove(it) }
                    }
                    answer(ex, 200, """{"eventsDeleted":1}""")
                }
                else -> answer(ex, 404, "{}")
            }
        }

        private fun answer(ex: HttpExchange, status: Int, body: String) {
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
    }

    companion object {
        private const val KEY = "test-intervals-key-0123456789"
        private const val ZONE = "Europe/Belgrade"
        private val icu by lazy { FakeIntervals() }

        private fun run(name: String) = WorkoutDefinition(
            sport = Sport.RUNNING, name = name,
            steps = listOf(WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(2400), StepTarget.HeartRateZone(2))),
        )

        @JvmStatic
        @DynamicPropertySource
        fun intervalsProperties(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.intervals.base-url") { "http://127.0.0.1:${icu.server.address.port}" }
            registry.add("fitplatform.intervals.sync-schedule") { "false" } // tests call it with the time they need
            registry.add("fitplatform.security.token-encryption-key") {
                Base64.getEncoder().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
            }
        }
    }
}
