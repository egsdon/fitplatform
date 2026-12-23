package io.fitplatform.backend.integration

import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.identity.UserRepository
import io.fitplatform.backend.integration.garmin.GarminKeys
import io.fitplatform.backend.post
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.friends.InviteDto
import io.fitplatform.contracts.api.integration.GarminKeyRequest
import kotlinx.datetime.toKotlinLocalDate
import io.fitplatform.contracts.api.profile.ValueSource
import io.fitplatform.contracts.api.progress.NightDto
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.integration.garmin.GarminHealthRepository
import io.fitplatform.backend.integration.garmin.GarminHealthReader
import io.fitplatform.backend.integration.garmin.GarminHealthSync
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.ActivityImportService
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.delete
import io.fitplatform.backend.get
import io.fitplatform.backend.integration.garmin.GarminConnectionService
import io.fitplatform.backend.integration.garmin.GarminHistory
import io.fitplatform.backend.integration.garmin.GarminPersonalClient
import io.fitplatform.backend.integration.garmin.GarminProperties
import io.fitplatform.backend.integration.garmin.GarminSyncRepository
import io.fitplatform.backend.integration.garmin.GarminSyncService
import io.fitplatform.backend.integration.garmin.GarminVo2max
import io.fitplatform.backend.postAction
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.activity.ActivitySource
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.integration.AccessTier
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.GarminSyncDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import io.fitplatform.contracts.api.integration.IntegrationStatus
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.contracts.api.progress.GarminFitnessAgeDto
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.TrainingEffectDto
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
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
 * The owner's activities, from a stand-in for Garmin's Personal API that answers as its documentation says: the key
 * buys a token, the list is newest first, and a download is a ZIP with the original file.
 */
class GarminSyncTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var props: GarminProperties
    @Autowired private lateinit var connection: GarminConnectionService
    @Autowired private lateinit var keys: GarminKeys
    @Autowired private lateinit var security: SecurityProperties
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var repo: GarminSyncRepository
    @Autowired private lateinit var integrations: IntegrationRepository
    @Autowired private lateinit var imports: ActivityImportService
    @Autowired private lateinit var healthRepo: GarminHealthRepository
    @Autowired private lateinit var profiles: ProfileRepository

    private class TestClock(var at: Instant = Instant.now()) : Clock() {
        override fun instant(): Instant = at
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = object : Clock() {
            override fun instant(): Instant = at
            override fun getZone(): ZoneId = zone
            override fun withZone(other: ZoneId): Clock = this@TestClock.withZone(other)
        }
        fun forward(minutes: Long) { at = at.plusSeconds(minutes * 60) }
    }

    private lateinit var me: TokenResponse
    private val user get() = UUID.fromString(me.userId)
    private val clock = TestClock()

    /** As after a server start: nothing in memory. */
    private fun newSync(props: GarminProperties = this.props, keys: GarminKeys = this.keys, connection: GarminConnectionService = this.connection) = GarminPersonalClient(props, keys, clock).let { client ->
        GarminSyncService(props, connection, client, keys, repo, integrations, imports, GarminHealthSync(GarminHealthReader(client), healthRepo, profiles, clock), clock)
    }
    private lateinit var sync: GarminSyncService

    @BeforeEach
    fun freshStart() {
        jdbc.sql("delete from user_account where email = :e").param("e", OWNER).update()
        garmin.reset()
        me = register(email = OWNER)
        sync = newSync()
    }

    @Test
    fun `the owner is connected from the start, and a finished run arrives when the app opens`() {
        val before = status()
        assertTrue(before.configured)
        assertEquals(IntegrationStatus.CONNECTED, before.status)
        assertEquals(AccessTier.PERSONAL, before.accessTier)
        assertTrue(before.capabilities.activityImport)
        assertFalse(before.capabilities.workoutPublish)
        assertNull(before.lastSuccessfulSyncAt)

        garmin.add(1, "2026-12-01")
        assertEquals(GarminSyncDto(checked = true, imported = 1), sync.checkNow(user))
        assertEquals(listOf(ActivitySource.GARMIN.name), sources())
        assertNotNull(status().lastSuccessfulSyncAt)

        garmin.add(2, "2026-12-02")
        clock.forward(5)
        assertEquals(GarminSyncDto(checked = true, imported = 1), sync.checkNow(user))
        clock.forward(5)
        assertEquals(GarminSyncDto(checked = true, imported = 0), sync.checkNow(user))
        assertEquals(listOf(1L, 2L), garmin.downloads.toList(), "Each file once")
        assertEquals(1, garmin.tokenCalls.size, "One token for the day")
        assertEquals("ApiKey $KEY", garmin.tokenCalls.single())
    }

    @Test
    fun `the app's request checks Garmin, and only for someone signed in`() {
        garmin.add(1, "2026-12-01")
        assertEquals(401, perform(postAction(ApiPaths.GARMIN_SYNC)).response.status)
        assertEquals(GarminSyncDto(checked = true, imported = 1), perform(postAction(ApiPaths.GARMIN_SYNC, me.accessToken)).decode<GarminSyncDto>())
        // Opened again right away: Garmin isn't asked twice.
        val lists = garmin.lists.size
        assertEquals(GarminSyncDto(checked = true, imported = 0), perform(postAction(ApiPaths.GARMIN_SYNC, me.accessToken)).decode<GarminSyncDto>())
        assertEquals(lists, garmin.lists.size)
    }

    @Test
    fun `a long history comes over run by run, newest first, and each file once`() {
        // 70 days, with three on one day across the page's edge.
        val first = LocalDate.parse("2026-08-01")
        repeat(70) { garmin.add(100L + it, first.plusDays(it.toLong()).toString()) }
        garmin.add(201, first.plusDays(20).toString(), hour = 12)
        garmin.add(202, first.plusDays(20).toString(), hour = 18)

        sync.runDue()
        assertEquals(20, garmin.downloads.size)
        assertEquals(169L, garmin.downloads.first())
        assertEquals(150L, garmin.downloads.last())
        repeat(5) { clock.forward(10); sync.runDue() }

        assertEquals(72, garmin.downloads.size)
        assertEquals(72, garmin.downloads.toSet().size)
        assertEquals(72, sources().size)
        assertTrue(repo.history(user)!!.done)

        // All there: only the newest page is read from now on.
        garmin.lists.clear()
        clock.forward(10)
        sync.runDue()
        assertEquals(1, garmin.lists.size)
    }

    @Test
    fun `more new activities than one run takes are all found later`() {
        garmin.add(1, "2026-06-01")
        sync.runDue()
        val first = LocalDate.parse("2026-07-01")
        repeat(65) { garmin.add(10L + it, first.plusDays(it.toLong()).toString()) }
        repeat(6) { clock.forward(10); sync.runDue() }
        assertEquals(66, sources().size)
        assertEquals(66, garmin.downloads.size)
    }

    @Test
    fun `an app asking goes ahead of the history`() {
        val first = LocalDate.parse("2026-08-01")
        repeat(15) { garmin.add(100L + it, first.plusDays(it.toLong()).toString()) }
        val inDownload = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        garmin.onDownload = { id -> if (id == 110L) { inDownload.countDown(); goOn.await(20, TimeUnit.SECONDS) } }
        val history = thread { sync.runDue() }
        assertTrue(inDownload.await(20, TimeUnit.SECONDS))

        garmin.add(500, "2026-12-02")
        clock.forward(5)
        var result: GarminSyncDto? = null
        val app = thread { result = sync.checkNow(user) }
        while (app.state != Thread.State.TIMED_WAITING) Thread.sleep(5)
        goOn.countDown()
        app.join(20_000)
        history.join(20_000)
        // After 114 down to 110, the history gave way; then the new one came before the rest of it.
        assertEquals(listOf(114L, 113L, 112L, 111L, 110L, 500L), garmin.downloads.take(6))
        assertTrue(assertNotNull(result).imported >= 1)
    }

    @Test
    fun `activities without a FIT file are passed over, once`() {
        garmin.add(1, "2026-12-01", file = null) // entered by hand: 404
        garmin.add(2, "2026-12-02", file = zip("activity.tcx" to "<xml/>".encodeToByteArray()))
        garmin.add(3, "2026-12-03", file = zip("broken.fit" to FitFixtures.activity().copyOf(400)))
        garmin.add(4, "2026-12-04")
        assertEquals(GarminSyncDto(checked = true, imported = 1), sync.checkNow(user))
        repeat(3) { clock.forward(60); sync.runDue() }
        assertEquals(4, garmin.downloads.size)
        assertEquals(listOf("NO_FILE", "NO_FILE", "UNREADABLE", "IMPORTED"), results())
        assertNull(status().lastError)
    }

    @Test
    fun `a file uploaded before isn't doubled, and one deleted here stays deleted`() {
        val file = FitFixtures.activity(spec("2026-12-01"))
        importFit(me.accessToken, file)
        garmin.add(1, "2026-12-01", file = zip("1_ACTIVITY.fit" to file))
        garmin.add(2, "2026-12-02")
        assertEquals(1, sync.checkNow(user).imported)
        assertEquals(listOf("DUPLICATE", "IMPORTED"), results())

        val fromGarmin = jdbc.sql("select id from activity where user_id = :u and source = 'GARMIN' and deleted_at is null")
            .param("u", user).query(UUID::class.java).single()
        assertEquals(204, perform(delete(ApiPaths.activity(fromGarmin.toString()), me.accessToken)).response.status)
        repeat(2) { clock.forward(10); sync.runDue() }
        assertEquals(2, garmin.downloads.size)
        assertEquals(listOf(ActivitySource.FIT_UPLOAD.name), sources())
    }

    @Test
    fun `a download that fails is tried again, further and further apart`() {
        garmin.add(1, "2026-12-01", status = 500)
        garmin.add(2, "2026-12-02")
        assertEquals(1, sync.checkNow(user).imported)
        assertEquals(listOf("FAILED", "IMPORTED"), results())
        assertNull(status().lastError, "One bad file isn't the connection's problem")

        clock.forward(5)
        sync.runDue()
        assertEquals(1, garmin.downloads.count { it == 1L }, "Not yet")
        clock.forward(10)
        sync.runDue()
        assertEquals(2, garmin.downloads.count { it == 1L })
        clock.forward(30)
        sync.runDue()
        assertEquals(2, garmin.downloads.count { it == 1L }, "40 minutes after the second")

        garmin.add(1, "2026-12-01")
        clock.forward(15)
        sync.runDue()
        assertEquals(listOf("IMPORTED", "IMPORTED"), results())

        garmin.add(3, "2026-12-03", status = 500)
        repeat(60) { clock.forward(24 * 60); sync.runDue() }
        assertEquals(6, garmin.downloads.count { it == 3L }, "Then left alone")
    }

    @Test
    fun `Garmin being down is said, and cleared once it answers`() {
        garmin.add(1, "2026-12-01")
        garmin.listStatus = 503
        assertEquals(GarminSyncDto(checked = false, imported = 0), sync.checkNow(user))
        assertEquals(IntegrationStatus.CONNECTED, status().status)
        assertContains(assertNotNull(status().lastError), "tries again by itself")
        garmin.listStatus = 200
        clock.forward(10)
        sync.runDue()
        assertNull(status().lastError)
        assertEquals(1, sources().size)
    }

    @Test
    fun `told to slow down, it waits as long as Garmin says`() {
        garmin.add(1, "2026-12-01")
        garmin.listStatus = 429
        garmin.retryAfter = "3600"
        sync.runDue()
        assertContains(assertNotNull(status().lastError), "slow down")
        garmin.listStatus = 200
        val asked = garmin.lists.size
        clock.forward(59)
        sync.runDue()
        assertEquals(GarminSyncDto(checked = false, imported = 0), sync.checkNow(user))
        assertEquals(asked, garmin.lists.size)
        clock.forward(2)
        sync.runDue()
        assertEquals(1, sources().size)
        assertNull(status().lastError)
    }

    @Test
    fun `a token that ended early is replaced, and a day-old one before it ends`() {
        garmin.add(1, "2026-12-01")
        sync.checkNow(user)
        garmin.token = "second"
        garmin.add(2, "2026-12-02")
        clock.forward(10)
        sync.runDue()
        assertEquals(2, sources().size)
        assertEquals(2, garmin.tokenCalls.size)
        clock.forward(24 * 60)
        sync.runDue()
        assertEquals(3, garmin.tokenCalls.size)
    }

    @Test
    fun `the token is found in each shape Garmin might send it in`() {
        for (answer in listOf("{\"accessToken\":\"%s\",\"expiresIn\":86400}", "{\"token\":\"%s\"}", "\"%s\"", "%s", "{\"access_token\":\"%s\",\"expires_in\":\"86399\"}")) {
            garmin.tokenAnswer = answer
            assertTrue(newSync().checkNow(user).checked, answer)
        }
        garmin.token = "t:|"
        garmin.tokenAnswer = DEFAULT_ANSWER
        assertTrue(newSync().checkNow(user).checked, "Short and unusual, but in the field for it")
        garmin.tokenAnswer = "{\"somethingElse\":\"%s\"}"
        assertFalse(newSync().checkNow(user).checked)
        garmin.tokenAnswer = "<html>%s</html>"
        assertFalse(newSync().checkNow(user).checked)
    }

    @Test
    fun `a key Garmin refuses needs a new one, and connecting again picks up from there`() {
        garmin.add(1, "2026-12-01")
        garmin.tokenStatus = 401
        assertEquals(GarminSyncDto(checked = false, imported = 0), sync.checkNow(user))
        val refused = status()
        assertEquals(IntegrationStatus.NEEDS_REAUTH, refused.status)
        assertContains(assertNotNull(refused.lastError), "Create a new one")
        assertFalse(KEY in refused.lastError!!)

        // Not asked over and over.
        clock.forward(10)
        sync.runDue()
        assertEquals(1, garmin.tokenCalls.size)

        // "Connect again" with the same key says it didn't work; with a good one, it does.
        assertContains(sync.connect(user).authorizeUrl, "result=error")
        garmin.tokenStatus = 200
        assertEquals("fitplatform://integrations/garmin?result=connected", sync.connect(user).authorizeUrl)
        assertEquals(IntegrationStatus.CONNECTED, status().status)
        assertNull(status().lastError)
        assertEquals(1, sync.checkNow(user).imported)
    }

    @Test
    fun `a new key given in the app takes over, and is kept encrypted`() {
        garmin.add(1, "2026-12-01")
        garmin.accepted = setOf("new-key")
        assertFalse(sync.checkNow(user).checked)
        assertEquals(IntegrationStatus.NEEDS_REAUTH, status().status)
        assertTrue(status().takesKey)

        val wrong = perform(post(ApiPaths.GARMIN_KEY, GarminKeyRequest("wrong-key"), me.accessToken))
        assertEquals(ErrorCodes.GARMIN_KEY_REFUSED, wrong.problem(400).code)
        assertEquals(ErrorCodes.VALIDATION_FAILED, perform(post(ApiPaths.GARMIN_KEY, GarminKeyRequest("two words"), me.accessToken)).problem(400).code)
        assertEquals(IntegrationStatus.NEEDS_REAUTH, status().status, "a wrong key changes nothing")

        val saved = perform(post(ApiPaths.GARMIN_KEY, GarminKeyRequest(" new-key\n"), me.accessToken))
        assertEquals(200, saved.response.status)
        assertFalse("new-key" in saved.response.contentAsString)
        assertEquals(IntegrationStatus.CONNECTED, saved.decode<IntegrationDto>().status)
        assertNull(status().lastError)
        val stored = jdbc.sql("select api_key_enc from garmin_key where user_id = :u").param("u", user).query { rs, _ -> rs.getBytes(1) }.single()
        assertFalse("new-key" in stored.decodeToString())

        // Also after a restart, and before the server's own.
        clock.forward(24 * 60)
        garmin.tokenCalls.clear()
        assertEquals(1, newSync().checkNow(user).imported)
        assertEquals(listOf("ApiKey new-key"), garmin.tokenCalls.toList())

        // When it ends, the server's own is tried too.
        garmin.accepted = setOf(KEY)
        assertTrue(newSync().checkNow(user).checked)

        // Disconnecting forgets it.
        assertEquals(204, perform(delete(ApiPaths.INTEGRATION_GARMIN, me.accessToken)).response.status)
        assertEquals(listOf(KEY), keys.all(user))
    }

    @Test
    fun `Garmin being down keeps the key that is there`() {
        garmin.tokenStatus = 500
        val res = perform(post(ApiPaths.GARMIN_KEY, GarminKeyRequest("new-key"), me.accessToken))
        assertEquals(ErrorCodes.GARMIN_UNAVAILABLE, res.problem(502).code)
        assertEquals(listOf(KEY), keys.all(user))
        assertEquals(401, perform(post(ApiPaths.GARMIN_KEY, GarminKeyRequest("new-key"))).response.status)
    }

    @Test
    fun `a server without a key of its own starts with the one from the app`() {
        garmin.add(1, "2026-12-01")
        val none = props.copy(personalApiKey = "")
        val noKeys = GarminKeys(none, security, users, jdbc)
        val conn = GarminConnectionService(none, security, integrations, noKeys, clock)
        val own = newSync(none, noKeys, conn)
        assertFalse(conn.status(user).configured)
        assertTrue(conn.status(user).takesKey)
        assertFalse(conn.status(UUID.randomUUID()).takesKey, "only the owner")
        own.runDue()
        assertEquals(0, garmin.tokenCalls.size)

        val now = own.connectWithKey(user, "new-key")
        assertTrue(now.configured && now.capabilities.activityImport)
        assertEquals(IntegrationStatus.CONNECTED, now.status)
        assertEquals(1, own.checkNow(user).imported)

        conn.disconnect(user)
        assertFalse(conn.status(user).configured)
        assertEquals(IntegrationStatus.NOT_CONNECTED, conn.status(user).status)
        assertFalse(own.checkNow(user).checked)
    }

    @Test
    fun `a friend can't give a key, and two keys on one server stay apart`() {
        val code = perform(postAction(ApiPaths.FRIENDS_INVITES, me.accessToken)).decode<InviteDto>().code
        val friend = perform(post(ApiPaths.AUTH_REGISTER, RegisterRequest(uniqueEmail(), "correct horse battery", "Ana", "Europe/Belgrade", code))).decode<TokenResponse>()
        val ana = UUID.fromString(friend.userId)
        fun hers() = perform(get(ApiPaths.INTEGRATIONS, friend.accessToken)).decode<List<IntegrationDto>>().single()
        garmin.add(1, "2026-12-01")
        assertFalse(hers().configured)
        assertFalse(hers().takesKey)
        assertEquals(ErrorCodes.GARMIN_NOT_CONFIGURED, perform(post(ApiPaths.GARMIN_KEY, GarminKeyRequest("ana-key"), friend.accessToken)).problem(503).code)
        assertFalse(sync.checkNow(ana).checked)

        garmin.accepted = setOf(KEY, "ana-key")
        keys.save(ana, "ana-key", clock.instant())
        assertEquals(IntegrationStatus.CONNECTED, hers().status)
        assertEquals(listOf("ana-key"), keys.all(ana))
        assertEquals(listOf(KEY), keys.all(user))
        garmin.tokenCalls.clear()

        // Both in one scheduled run, each with their own key.
        val again = newSync()
        again.runDue()
        assertEquals(listOf("ApiKey $KEY", "ApiKey ana-key"), garmin.tokenCalls.toList())
        assertEquals(2, garmin.downloads.size)

        // One key ending stops only its owner.
        garmin.accepted = setOf(KEY)
        garmin.token = "second"
        garmin.add(2, "2026-12-02")
        clock.forward(10)
        again.runDue()
        assertEquals(IntegrationStatus.NEEDS_REAUTH, hers().status)
        assertEquals(IntegrationStatus.CONNECTED, status().status)
        assertEquals(2, sources().size)

        assertEquals(204, perform(delete(ApiPaths.INTEGRATION_GARMIN, friend.accessToken)).response.status)
        assertFalse(hers().configured)
        assertEquals(listOf(KEY), keys.all(user))
    }

    @Test
    fun `disconnecting stops the sync until connected again`() {
        garmin.add(1, "2026-12-01")
        assertEquals(204, perform(delete(ApiPaths.INTEGRATION_GARMIN, me.accessToken)).response.status)
        assertEquals(IntegrationStatus.NOT_CONNECTED, status().status)
        sync.runDue()
        assertEquals(GarminSyncDto(checked = false, imported = 0), sync.checkNow(user))
        assertEquals(0, garmin.tokenCalls.size)

        val back = perform(postAction(ApiPaths.GARMIN_CONNECT, me.accessToken)).decode<ConnectIntegrationDto>()
        assertEquals("fitplatform://integrations/garmin?result=connected", back.authorizeUrl)
        assertEquals(IntegrationStatus.CONNECTED, status().status)
        assertEquals(1, sync.checkNow(user).imported)
    }

    @Test
    fun `disconnecting also stops a run that is going on`() {
        repeat(6) { garmin.add(10L + it, "2026-12-0${it + 1}") }
        garmin.onDownload = { id -> if (id == 14L) connection.disconnect(user) }
        sync.runDue()
        assertEquals(listOf(15L, 14L), garmin.downloads.toList())
        assertEquals(IntegrationStatus.NOT_CONNECTED, status().status)

        // Connected again, the history starts over, and only the missing ones are downloaded.
        garmin.onDownload = {}
        sync.connect(user)
        assertEquals(GarminHistory(), repo.history(user))
        sync.runDue()
        assertEquals(listOf(15L, 14L, 13L, 12L, 11L, 10L), garmin.downloads.toList())
        assertTrue(repo.history(user)!!.done)
    }

    @Test
    fun `the key is the owner's, so nobody else gets anything through it`() {
        garmin.add(1, "2026-12-01")
        val other = UUID.randomUUID()
        assertEquals(GarminSyncDto(checked = false, imported = 0), sync.checkNow(other))
        assertFalse(connection.status(other).configured)
        assertEquals(IntegrationStatus.NOT_CONNECTED, connection.status(other).status)
        assertEquals(0, garmin.tokenCalls.size)

        // Before the owner has an account there is nobody to sync for, but the key is checked, once.
        jdbc.sql("delete from user_account where email = :e").param("e", OWNER).update()
        repeat(2) { sync.runDue() }
        assertEquals(1, garmin.tokenCalls.size)
        assertEquals(0, garmin.lists.size)
    }

    @Test
    fun `Garmin's own VO2max comes along, a year and more of it, and shows in the progress`() {
        atNoon()
        val today = LocalDate.ofInstant(clock.at, ZoneOffset.UTC)
        garmin.vo2max[today.minusDays(400)] = "\"vo2MaxPreciseValue\":47.12,\"vo2MaxValue\":47.0"
        garmin.vo2max[today.minusDays(20)] = "\"vo2MaxPreciseValue\":50.26,\"vo2MaxValue\":50.0"
        garmin.vo2max[today.minusDays(2)] = "\"vo2MaxPreciseValue\":null,\"vo2MaxValue\":51.0"
        garmin.vo2max[today.minusDays(1)] = "\"vo2MaxPreciseValue\":0,\"vo2MaxValue\":0"
        garmin.add(1, today.minusDays(2).toString())
        repeat(5) { clock.forward(10); sync.runDue() }

        assertEquals(listOf(47 to 47.12, 50 to 50.26, 51 to null), repo.vo2max(user, today.minusDays(500), today).map { it.value to it.precise })
        val asked = garmin.vo2maxCalls.toList()
        assertEquals(today.minusDays(460), asked.minOf { it.first })
        assertTrue(asked.all { (from, to) -> from <= to && to <= today && to < from.plusDays(28) }, "A month at a time")

        val p = perform(get("${ApiPaths.PROGRESS}?weeks=12", me.accessToken)).decode<ProgressDto>()
        val mine = assertNotNull(p.garminVo2max)
        assertEquals(51, mine.value)
        assertNull(mine.precise, "Garmin sent only the whole number for that day")
        assertEquals(today.minusDays(2).toString(), mine.on.toString())
        assertEquals(listOf(50.26, 51.0), mine.weeks.map { it.vo2max }.distinct())
        assertTrue(p.garminSourced)
        assertContains(accountJson(), "\"garminVo2max\":[{\"on\":\"${today.minusDays(400)}\",\"value\":47,\"precise\":47.12}", message = "in the export too")

        // Then only now and again, until a new activity: that one brings its own.
        garmin.vo2maxCalls.clear()
        clock.forward(10)
        sync.runDue()
        assertEquals(0, garmin.vo2maxCalls.size)
        garmin.vo2max[today] = "\"vo2MaxPreciseValue\":51.4,\"vo2MaxValue\":51.0"
        garmin.add(2, today.toString())
        clock.forward(1)
        assertEquals(1, sync.checkNow(user).imported)
        assertEquals(1, garmin.vo2maxCalls.size)
        assertEquals(GarminVo2max(today, 51, 51.4), repo.vo2max(user, today, today).single())
    }

    @Test
    fun `no VO2max from Garmin doesn't hold up the activities`() {
        garmin.vo2maxStatus = 500
        garmin.add(1, "2026-12-01")
        sync.runDue()
        assertEquals(listOf("IMPORTED"), results())
        assertNull(status().lastError)
        assertNull(perform(get(ApiPaths.PROGRESS, me.accessToken)).decode<ProgressDto>().garminVo2max)

        // Asked again after a few hours, not every ten minutes.
        val calls = garmin.vo2maxCalls.size
        clock.forward(10)
        sync.runDue()
        assertEquals(calls, garmin.vo2maxCalls.size)
        garmin.vo2maxStatus = 200
        clock.forward(6 * 60)
        sync.runDue()
        assertTrue(garmin.vo2maxCalls.size > calls)
    }

    @Test
    fun `a 404 means no VO2max for those days`() {
        atNoon()
        val asked = LocalDate.ofInstant(clock.at, ZoneOffset.UTC)
        garmin.vo2maxStatus = 404
        garmin.add(1, "2026-12-01")
        repeat(6) { clock.forward(10); sync.runDue() }
        assertNull(status().lastError)
        assertEquals(asked.minusDays(460), repo.vo2maxFrom(user))
    }

    @Test
    fun `Garmin's sleep, HRV, Body Battery, resting heart rate and weight come along, and show on Progress`() {
        val today = today()
        garmin.sleep[today] = """"sleepTimeSeconds":26100,"deepSleepSeconds":5400,"lightSleepSeconds":13500,"remSleepSeconds":6000,"awakeSleepSeconds":1200,"sleepScores":{"overall":{"value":82,"qualifierKey":"GOOD"}}"""
        garmin.sleep[today.minusDays(1)] = """"sleepTimeSeconds":0,"sleepScores":{}"""
        garmin.hrv[today] = """"lastNightAvg":52,"weeklyAvg":50,"status":"BALANCED","baseline":{"lowUpper":40,"balancedLow":45,"balancedUpper":60}"""
        garmin.summaries[today] = """"heartRate":{"minValue":44,"maxValue":150,"restingValue":48},"bodyBattery":{"minValue":20,"maxValue":90,"latestValue":75},"movement":{"steps":{"value":8412,"goal":10000}},"stress":{"avgLevel":31}"""
        garmin.summaries[today.minusDays(1)] = """"heartRate":{"restingValue":50},"bodyBattery":{"maxValue":0},"movement":{"steps":{"value":0,"goal":10000}},"stress":{"avgLevel":-1}"""
        garmin.weights[today.minusDays(3)] = 72.4
        sync.runDue()

        val r = assertNotNull(perform(get("${ApiPaths.PROGRESS}?weeks=12", me.accessToken)).decode<ProgressDto>().also { assertTrue(it.garminSourced) }.recovery)
        assertEquals(
            NightDto(today.toKotlinLocalDate(), 26100, 5400, 13500, 6000, 1200, 82, hrv = 52, hrvStatus = "BALANCED", hrvLow = 45, hrvHigh = 60),
            r.lastNight,
        )
        assertEquals(listOf(75, 90, 48), listOf(r.bodyBattery, r.bodyBatteryHigh, r.restingHr))
        assertEquals(listOf(8412, 10000, 31), listOf(r.steps, r.stepGoal, r.stress))
        assertEquals(72.4 to today.minusDays(3).toKotlinLocalDate(), r.weightKg to r.weightOn)
        assertContains(accountJson(), "\"garminHealth\":[{\"on\":\"${today.minusDays(3)}\",\"weightKg\":72.4}")
        assertEquals(12, r.weeks.size)
        val week = r.weeks.last()
        // Yesterday's night of no sleep and Body Battery of 0 are left out; its resting heart rate counts, if in this week.
        val restingThisWeek = if (today.dayOfWeek == java.time.DayOfWeek.MONDAY) 48 else 49
        assertEquals(listOf(26100, 82, 52, restingThisWeek, 90), listOf(week.sleepSeconds, week.sleepScore, week.hrv, week.restingHr, week.bodyBatteryHigh))
        // Yesterday's 0 steps (watch not worn) and stress of -1 (Garmin couldn't tell) are left out.
        assertEquals(listOf(8412, 31), listOf(week.steps, week.stress))
        assertTrue(r.weeks.dropLast(1).all { it.sleepSeconds == null && it.hrv == null }, "nothing made up for weeks without data")
    }

    @Test
    fun `Garmin's training effect comes with each run, and for runs already here once the list is gone through again`() {
        garmin.add(1, "2026-12-01")
        garmin.items.getValue(1).fields = ""","aerobicTrainingEffect":3.43,"anaerobicTrainingEffect":1.2,"trainingEffectLabel":"TEMPO",""" +
            """"aerobicTrainingEffectMessage":"IMPROVING_AEROBIC_BASE_8""""
        garmin.add(2, "2026-12-02")
        sync.runDue()
        assertEquals(TrainingEffectDto(3.4, 1.2, "TEMPO"), detailOf("2026-12-01").trainingEffect)
        assertNull(detailOf("2026-12-02").trainingEffect, "none when Garmin has none")

        // Garmin rated the second one later, as after this server first had it: the list is gone through again (V19).
        garmin.items.getValue(2).fields = ""","aerobicTrainingEffect":2.1,"anaerobicTrainingEffect":0.0,"trainingEffectLabel":"AEROBIC_BASE""""
        repo.saveHistory(user, GarminHistory(), kotlin.time.Instant.fromEpochMilliseconds(clock.instant().toEpochMilli()))
        clock.forward(10)
        sync.runDue()
        assertEquals(TrainingEffectDto(2.1, 0.0, "AEROBIC_BASE"), detailOf("2026-12-02").trainingEffect)
        assertEquals(listOf(2L, 1L), garmin.downloads.toList(), "newest first, and nothing downloaded twice")
    }

    @Test
    fun `intensity minutes count from the first day of Garmin's week, and fitness age is Garmin's`() {
        val today = today()
        garmin.weekStartsOn = "sunday"
        garmin.fitnessAge = """{"chronologicalAge":31,"fitnessAge":27.46,"achievableFitnessAge":25.0,"previousFitnessAge":28.0,"lastUpdated":"2026-12-20T07:00:00.0"}"""
        // From last Sunday to today, Garmin's week, and the Saturday before, which isn't in it.
        val sunday = today.minusDays(((today.dayOfWeek.value % 7)).toLong())
        val minutes = mutableMapOf<LocalDate, Int>()
        garmin.summaries[sunday.minusDays(1)] = """"intensityMinutes":{"goal":150,"moderate":40,"vigorous":0}"""
        minutes[sunday.minusDays(1)] = 40
        var d = sunday
        while (d <= today) {
            garmin.summaries[d] = """"intensityMinutes":{"goal":150,"moderate":10,"vigorous":5}"""
            minutes[d] = 20
            d = d.plusDays(1)
        }
        val expected = minutes.filterKeys { it >= sunday }.values.sum()
        val monday = today.minusDays(today.dayOfWeek.value - 1L)
        sync.runDue()

        val p = perform(get("${ApiPaths.PROGRESS}?weeks=12", me.accessToken)).decode<ProgressDto>()
        assertEquals(GarminFitnessAgeDto(27.5, 31), p.garminFitnessAge)
        assertTrue(p.garminSourced)
        val r = assertNotNull(p.recovery)
        assertEquals(expected to 150, r.intensityMinutes to r.intensityGoal, "a vigorous minute counts twice, from Sunday on")
        // The chart's weeks run Monday to Sunday: this one has the days since Monday.
        assertEquals(minutes.filterKeys { it >= monday }.values.sum(), r.weeks.last().intensityMinutes)
        assertContains(accountJson(), "\"garminFitness\":{\"fitnessAge\":27.5,\"age\":31,\"weekStartsOn\":\"SUNDAY\"}")
        assertContains(accountJson(), "\"intensityModerate\":10,\"intensityVigorous\":5,\"intensityGoal\":150")
    }

    @Test
    fun `no fitness age from Garmin leaves it out`() {
        sync.runDue()
        assertNull(perform(get("${ApiPaths.PROGRESS}?weeks=12", me.accessToken)).decode<ProgressDto>().garminFitnessAge)
        assertTrue(garmin.healthCalls.any { it.first == "fitness age" && it.second == today() })
    }

    @Test
    fun `the year before comes a month at a time, then only the newest days now and again`() {
        // The test moves the clock almost 4 hours: from 08:00, its day stays the same day whenever it runs.
        clock.at = today().plusDays(1).atTime(8, 0).atZone(java.time.ZoneId.of("Europe/Belgrade")).toInstant()
        val today = today()
        garmin.sleep[today.minusDays(300)] = """"sleepTimeSeconds":25000"""
        garmin.summaries[today.minusDays(360)] = """"heartRate":{"restingValue":52}"""
        repeat(15) { clock.forward(10); sync.runDue() }

        val calls = garmin.healthCalls.toList().filter { it.first != "zones" }
        for (kind in listOf("sleep", "hrv", "summary", "weight")) {
            val mine = calls.filter { it.first == kind }
            assertEquals(today.minusDays(371), mine.minOf { it.second }, kind)
            assertTrue(mine.all { (_, from, to) -> from <= to && to <= today && (kind == "summary" || to < from.plusDays(31)) }, "$kind: a month at a time")
        }
        val stored = healthRepo.days(user, today.minusDays(400), today)
        assertEquals(25000, stored.single { it.day == today.minusDays(300) }.sleepSeconds)
        assertEquals(52, stored.single { it.day == today.minusDays(360) }.restingHr)

        // Done: within the hour, nothing more; after it, the newest days, and when the app opens after 15 minutes.
        garmin.healthCalls.clear()
        clock.forward(10)
        sync.runDue()
        assertEquals(emptyList(), garmin.healthCalls.toList())
        clock.forward(60)
        sync.runDue()
        assertEquals(setOf(today.minusDays(2)), garmin.healthCalls.filter { it.first == "sleep" }.map { it.second }.toSet())
        garmin.healthCalls.clear()
        clock.forward(16)
        sync.checkNow(user)
        assertEquals(4, garmin.healthCalls.size, "sleep, HRV, summaries and weight")
    }

    @Test
    fun `Garmin's zones and weight go into the profile, and a weight typed in the app stays until a newer one`() {
        val today = today()
        garmin.zones = """[{"sport":"DEFAULT","trainingMethod":"HR_MAX","zone1Floor":100,"zone2Floor":120,"zone3Floor":140,"zone4Floor":160,"zone5Floor":175,"maxHeartRateUsed":190,"restingHeartRateUsed":50},
            {"sport":"RUNNING","trainingMethod":"HR_RESERVE","zone1Floor":110,"zone2Floor":130,"zone3Floor":150,"zone4Floor":165,"zone5Floor":178,"maxHeartRateUsed":192,"restingHeartRateUsed":48,"lactateThresholdHeartRateUsed":170}]"""
        garmin.weights[today.minusDays(2)] = 72.44
        sync.runDue()

        assertEquals("110,130,150,165,178/192", healthRepo.hrZones(user).toString(), "running's, not the default")
        val p = assertNotNull(profiles.find(user))
        assertEquals(listOf(192, 48), listOf(p.maxHr, p.restingHr))
        assertEquals(listOf(ValueSource.MEASURED, ValueSource.MEASURED), listOf(p.maxHrSource, p.restingHrSource))
        assertEquals(72.4, p.weightKg)

        jdbc.sql("update user_profile set weight_kg = 70.0 where user_id = :u").param("u", user).update()
        clock.forward(61)
        sync.runDue()
        assertEquals(70.0, profiles.find(user)?.weightKg, "typed in the app: stays")
        garmin.weights[today] = 71.8
        clock.forward(61)
        sync.runDue()
        assertEquals(71.8, profiles.find(user)?.weightKg, "a newer one from Garmin")
    }

    @Test
    fun `no health data from Garmin doesn't hold up the activities`() {
        garmin.sleepStatus = 500
        garmin.summaries[today()] = """"heartRate":{"restingValue":47}"""
        garmin.add(1, "2026-12-01")
        sync.runDue()
        assertEquals(listOf("IMPORTED"), results())
        assertNull(status().lastError)
        assertEquals(47, perform(get(ApiPaths.PROGRESS, me.accessToken)).decode<ProgressDto>().recovery?.restingHr)
    }

    /** Today where the test user lives, as Garmin files days. */
    /** For tests that let time pass: midnight stays far away, whenever they run. */
    private fun atNoon() { clock.at = LocalDate.ofInstant(clock.at, ZoneOffset.UTC).atTime(12, 0).toInstant(ZoneOffset.UTC) }

    private fun today(): LocalDate = LocalDate.ofInstant(clock.at, java.time.ZoneId.of("Europe/Belgrade"))

    /** account.json of the export, without spaces and line ends. */
    private fun accountJson(): String = ZipInputStream(perform(get(ApiPaths.ME_EXPORT, me.accessToken)).response.contentAsByteArray.inputStream()).use { zip ->
        @Suppress("ControlFlowWithEmptyBody")
        while (zip.nextEntry.name != AccountExportDto.ACCOUNT_FILE) { }
        zip.readBytes().decodeToString().replace(Regex("\\s"), "")
    }

    private fun status() = perform(get(ApiPaths.INTEGRATIONS, me.accessToken)).decode<List<IntegrationDto>>().single()

    /** The detail of the activity that started on [day]. */
    private fun detailOf(day: String): ActivityDetailDto {
        val id = jdbc.sql("select id from activity where user_id = :u and deleted_at is null and start_at::date = :d::date").param("u", user).param("d", day)
            .query { rs, _ -> rs.getString(1) }.single()
        return perform(get(ApiPaths.activity(id), me.accessToken)).decode<ActivityDetailDto>()
    }

    /** The sources of the activities here, by start. */
    private fun sources(): List<String> =
        jdbc.sql("select source from activity where user_id = :u and deleted_at is null order by start_at").param("u", user)
            .query { rs, _ -> rs.getString(1) }.list()

    private fun results(): List<String> =
        jdbc.sql("select result from garmin_activity where user_id = :u order by garmin_id").param("u", user).query { rs, _ -> rs.getString(1) }.list()

    /** Garmin's Personal API, as far as the server uses it. */
    private class FakeGarmin {
        /** [fields] are more of Garmin's fields for the list, such as its training effect. */
        class Item(val id: Long, val start: String, val file: ByteArray?, val status: Int, @Volatile var fields: String = "")

        val items = ConcurrentHashMap<Long, Item>()
        val tokenCalls = ConcurrentLinkedDeque<String>()
        val lists = ConcurrentLinkedDeque<String>()
        val downloads = ConcurrentLinkedDeque<Long>()
        @Volatile var token = "first"
        @Volatile var tokenAnswer = DEFAULT_ANSWER
        @Volatile var tokenStatus = 200

        /** The keys it takes; null: any. */
        @Volatile var accepted: Set<String>? = null
        @Volatile var listStatus = 200
        @Volatile var retryAfter: String? = null
        @Volatile var onDownload: (Long) -> Unit = {}

        /** The fields of "generic", by day. */
        val vo2max = ConcurrentHashMap<LocalDate, String>()
        val vo2maxCalls = ConcurrentLinkedDeque<Pair<LocalDate, LocalDate>>()
        @Volatile var vo2maxStatus = 200

        /** Health: each day's fields as Garmin sends them, and every request as (kind, from, to). */
        val sleep = ConcurrentHashMap<LocalDate, String>()
        val hrv = ConcurrentHashMap<LocalDate, String>()
        val summaries = ConcurrentHashMap<LocalDate, String>()
        val weights = ConcurrentHashMap<LocalDate, Double>()
        @Volatile var zones: String? = null
        @Volatile var fitnessAge: String? = null
        @Volatile var weekStartsOn = "monday"
        val healthCalls = ConcurrentLinkedDeque<Triple<String, LocalDate, LocalDate>>()
        @Volatile var sleepStatus = 200

        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/personalapitoken-service/personal-api/personal-api-key/token") { x ->
                tokenCalls += x.requestHeaders.getFirst("Authorization").orEmpty()
                val known = accepted?.let { tokenCalls.last().removePrefix("ApiKey ") in it } ?: true
                val ok = x.requestMethod == "POST" && tokenStatus == 200 && known
                x.answer(if (ok) 200 else if (!known) 401 else tokenStatus, if (ok) tokenAnswer.replace("%s", token).encodeToByteArray() else ByteArray(0))
            }
            createContext("/activitylist-service/activities/search/activities") { x ->
                if (!x.allowed()) return@createContext
                val q = x.requestURI.query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
                lists += x.requestURI.query
                retryAfter?.let { x.responseHeaders.add("Retry-After", it) }
                if (listStatus != 200) return@createContext x.answer(listStatus, ByteArray(0))
                val page = items.values.filter { i -> q["endDate"]?.let { i.start.take(10) <= it } ?: true }.sortedByDescending { it.start }
                    .drop(q.getValue("start").toInt()).take(q.getValue("limit").toInt())
                x.answer(200, page.joinToString(",", "[", "]") {
                    // The fixtures' files start at the same UTC time as their local time here.
                    """{"activityId":${it.id},"activityName":"Run","startTimeLocal":"${it.start}","startTimeGMT":"${it.start}","activityType":{"typeKey":"running"}${it.fields}}"""
                }.encodeToByteArray())
            }
            createContext("/metrics-service/metrics/maxmet/daily/") { x ->
                if (!x.allowed()) return@createContext
                val (from, to) = x.requestURI.path.split('/').takeLast(2).map(LocalDate::parse)
                vo2maxCalls += from to to
                if (vo2maxStatus != 200) return@createContext x.answer(vo2maxStatus, ByteArray(0))
                x.answer(200, vo2max.filterKeys { it in from..to }.entries.sortedBy { it.key }.joinToString(",", "[", "]") { (day, fields) ->
                    """{"generic":{"calendarDate":"$day",$fields},"cycling":{"calendarDate":"$day","vo2MaxPreciseValue":61.0,"vo2MaxValue":61.0}}"""
                }.encodeToByteArray())
            }
            createContext("/sleep-service/sleep/dailySleepSummariesByDate") { x ->
                if (!x.allowed()) return@createContext
                val (from, to) = x.range()
                healthCalls += Triple("sleep", from, to)
                if (sleepStatus != 200) return@createContext x.answer(sleepStatus, ByteArray(0))
                x.answer(200, sleep.within(from, to).joinToString(",", "[", "]") { (d, f) -> """{"calendarDate":"$d",$f}""" }.encodeToByteArray())
            }
            createContext("/hrv-service/hrv/daily/") { x ->
                if (!x.allowed()) return@createContext
                val (from, to) = x.requestURI.path.split('/').takeLast(2).map(LocalDate::parse)
                healthCalls += Triple("hrv", from, to)
                x.answer(200, hrv.within(from, to).joinToString(",", """{"userProfilePk":1,"hrvSummaries":[""", "]}") { (d, f) -> """{"calendarDate":"$d",$f}""" }.encodeToByteArray())
            }
            createContext("/usersummary-service/v2/dailysummaries") { x ->
                if (!x.allowed()) return@createContext
                val (from, to) = x.range()
                healthCalls += Triple("summary", from, to)
                x.answer(200, summaries.within(from, to).joinToString(",", """{"data":[""", "]}") { (d, f) -> """{"calendarDate":"$d",$f}""" }.encodeToByteArray())
            }
            createContext("/weight-service/weight/range/") { x ->
                if (!x.allowed()) return@createContext
                val (from, to) = x.requestURI.path.split('/').takeLast(2).map(LocalDate::parse)
                healthCalls += Triple("weight", from, to)
                x.answer(200, weights.within(from, to).joinToString(",", """{"dailyWeightSummaries":[""", "]}") { (d, kg) ->
                    """{"summaryDate":"$d","numOfWeightEntries":1,"latestWeight":{"calendarDate":"$d","weight":$kg}}"""
                }.encodeToByteArray())
            }
            createContext("/fitnessage-service/fitnessage/v2/") { x ->
                if (!x.allowed()) return@createContext
                healthCalls += Triple("fitness age", LocalDate.parse(x.requestURI.path.substringAfterLast('/')), LocalDate.MIN)
                x.answer(200, (fitnessAge ?: """{"chronologicalAge":31,"invalidReason":"USER_EMPTY_AGE"}""").encodeToByteArray())
            }
            createContext("/userprofile-service/userprofile/settings") { x ->
                if (!x.allowed()) return@createContext
                x.answer(200, """{"displayName":"x","firstDayOfWeek":{"dayId":${if (weekStartsOn == "sunday") 1 else 2},"dayName":"$weekStartsOn","sortOrder":1,"isPossibleFirstDay":true}}""".encodeToByteArray())
            }
            createContext("/biometric-service/heartRateZones/v2") { x ->
                if (!x.allowed()) return@createContext
                healthCalls += Triple("zones", LocalDate.MIN, LocalDate.MIN)
                x.answer(200, (zones ?: "[]").encodeToByteArray())
            }
            createContext("/download-service/files/activity/") { x ->
                if (!x.allowed()) return@createContext
                val id = x.requestURI.path.substringAfterLast('/').toLong()
                downloads += id
                onDownload(id)
                val item = items[id]
                when {
                    item == null || (item.file == null && item.status == 200) -> x.answer(404, ByteArray(0))
                    item.status != 200 -> x.answer(item.status, ByteArray(0))
                    else -> x.answer(200, item.file!!)
                }
            }
            executor = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
            start()
        }

        private fun HttpExchange.allowed(): Boolean {
            if (requestHeaders.getFirst("Authorization") == "Bearer $token") return true
            answer(401, ByteArray(0))
            return false
        }

        private fun HttpExchange.range(): Pair<LocalDate, LocalDate> {
            val q = requestURI.query.split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
            return LocalDate.parse(q.getValue("startDate")) to LocalDate.parse(q.getValue("endDate"))
        }

        private fun <V> Map<LocalDate, V>.within(from: LocalDate, to: LocalDate) = filterKeys { it in from..to }.entries.sortedBy { it.key }.map { it.key to it.value }

        private fun HttpExchange.answer(status: Int, body: ByteArray) {
            sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            responseBody.use { if (body.isNotEmpty()) it.write(body) }
        }

        fun add(id: Long, day: String, hour: Int = 7, status: Int = 200, file: ByteArray? = zip("${id}_ACTIVITY.fit" to FitFixtures.activity(spec(day, hour)))) {
            items[id] = Item(id, "$day %02d:00:00".format(hour), file, status)
        }

        fun reset() {
            items.clear(); tokenCalls.clear(); lists.clear(); downloads.clear()
            accepted = null; token = "first"; tokenAnswer = DEFAULT_ANSWER; tokenStatus = 200; listStatus = 200; retryAfter = null; onDownload = {}
            vo2max.clear(); vo2maxCalls.clear(); vo2maxStatus = 200
            sleep.clear(); hrv.clear(); summaries.clear(); weights.clear(); zones = null; healthCalls.clear(); sleepStatus = 200
            fitnessAge = null; weekStartsOn = "monday"
        }
    }

    companion object {
        private const val OWNER = "owner@example.com"
        private const val KEY = "test-personal-key"
        private const val DEFAULT_ANSWER = "{\"access_token\":\"%s\",\"token_type\":\"Bearer\",\"expires_in\":86400}"
        private val garmin by lazy { FakeGarmin() }

        private fun spec(day: String, hour: Int = 7) = FitFixtures.Spec(
            start = Instant.parse("${day}T%02d:00:00Z".format(hour)), distanceM = 600.0, pauseAtM = null,
        )

        private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z -> files.forEach { (name, bytes) -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
        }.toByteArray()

        @JvmStatic
        @DynamicPropertySource
        fun garminProperties(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.garmin.personal-api-key") { KEY }
            registry.add("fitplatform.garmin.personal-base-url") { "http://127.0.0.1:${garmin.server.address.port}" }
            registry.add("fitplatform.garmin.download-pause") { "0ms" }
            registry.add("fitplatform.garmin.sync-schedule") { "false" } // tests call it with the time they need
            registry.add("fitplatform.security.allowed-emails") { OWNER }
            registry.add("fitplatform.security.token-encryption-key") { java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 }) }
        }
    }
}
