package io.fitplatform.backend.push

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.put
import io.fitplatform.backend.putAction
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pushes against stand-ins for Google's and Apple's servers, which check what each documents: Google's JWT bearer
 * sign-in (RFC 7523) and FCM v1 message; Apple's ES256 provider token and background-notification headers.
 * Delivery to real phones is in docs/06-your-part.md, item 8.
 */
class PushTest : IntegrationTest() {

    @Autowired
    private lateinit var push: PushService

    @Autowired
    private lateinit var jdbc: JdbcClient

    @BeforeEach
    fun reset() {
        fcmMessages.clear()
        apnsRequests.clear()
    }

    @Test
    fun `an imported activity makes each phone refresh, and addresses Google or Apple call gone are forgotten`() {
        val me = register()
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, FCM_OK), me.accessToken)).expect(204)
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, FCM_GONE), me.accessToken)).expect(204)
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, APNS_OK), me.accessToken)).expect(204)
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, APNS_GONE), me.accessToken)).expect(204)

        importFit(me.accessToken, FitFixtures.activity(FitFixtures.Spec()))

        // Google: one sign-in as the service account, with an assertion signed by its key, kept for later pushes.
        val messages = List(2) { assertNotNull(fcmMessages.poll(10, TimeUnit.SECONDS), "FCM message ${it + 1}") }
        assertEquals(1, googleSignIns.size, "Signed in to Google once")
        val signIn = googleSignIns.single()
        assertEquals(GoogleAccess.GRANT_TYPE, signIn["grant_type"])
        val assertion = verifiedClaims(assertNotNull(signIn["assertion"]), "SHA256withRSA", google.public)
        assertEquals("RS256", assertion.header["alg"]?.jsonPrimitive?.content)
        assertEquals(CLIENT_EMAIL, assertion.claims["iss"]?.jsonPrimitive?.content)
        assertEquals(FcmSender.SCOPE, assertion.claims["scope"]?.jsonPrimitive?.content)
        assertEquals("$standIn/token", assertion.claims["aud"]?.jsonPrimitive?.content)
        assertEquals(3600, assertion.claims.getValue("exp").jsonPrimitive.long - assertion.claims.getValue("iat").jsonPrimitive.long)

        // FCM: a data-only message to each address, with the token from that sign-in.
        assertEquals(setOf(FCM_OK, FCM_GONE), messages.map { it.body["token"]?.jsonPrimitive?.content }.toSet())
        for (m in messages) {
            assertEquals("/v1/projects/$PROJECT_ID/messages:send", m.path)
            assertEquals("Bearer $ACCESS_TOKEN", m.authorization)
            assertEquals(PushDeviceDto.DATA_SYNC, m.body["data"]?.jsonObject?.get(PushDeviceDto.DATA_KEY)?.jsonPrimitive?.content)
            assertNull(m.body["notification"], "Nothing is shown")
            assertEquals(PushDeviceDto.DATA_SYNC, m.body["android"]?.jsonObject?.get("collapse_key")?.jsonPrimitive?.content)
        }

        // APNs: a background notification to each address, with a provider token signed by the .p8 key.
        val requests = List(2) { assertNotNull(apnsRequests.poll(10, TimeUnit.SECONDS), "APNs request ${it + 1}") }
        assertEquals(setOf("/3/device/$APNS_OK", "/3/device/$APNS_GONE"), requests.map { it.path }.toSet())
        for (r in requests) {
            assertEquals(TOPIC, r.headers["apns-topic"])
            assertEquals("background", r.headers["apns-push-type"])
            assertEquals("5", r.headers["apns-priority"])
            assertNotNull(r.headers["apns-expiration"]?.toLongOrNull())
            val token = verifiedClaims(assertNotNull(r.headers["authorization"]).removePrefix("bearer "), "SHA256withECDSAinP1363Format", apple.public)
            assertEquals("ES256", token.header["alg"]?.jsonPrimitive?.content)
            assertEquals(KEY_ID, token.header["kid"]?.jsonPrimitive?.content)
            assertEquals(TEAM_ID, token.claims["iss"]?.jsonPrimitive?.content)
            assertEquals(1, r.body["aps"]?.jsonObject?.get("content-available")?.jsonPrimitive?.int)
            assertEquals(setOf("content-available"), r.body.getValue("aps").jsonObject.keys, "Nothing that would show or sound")
        }

        eventually { assertEquals(setOf(FCM_OK, APNS_OK), tokens(UUID.fromString(me.userId))) }
    }

    @Test
    fun `someone who asks to follow, and a rival who ran, make the phone look`() {
        val me = register()
        val other = register()
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, FCM_OK), me.accessToken)).expect(204)
        perform(putAction(ApiPaths.personFollow(me.userId), other.accessToken)).expect(200)
        assertNotNull(fcmMessages.poll(10, TimeUnit.SECONDS), "asked")

        // Someone else: one phone gets no two pushes this close together.
        val chaser = register()
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, FCM_OK), chaser.accessToken)).expect(204)
        val (a, b) = UUID.fromString(chaser.userId) to UUID.fromString(other.userId)
        for ((x, y) in listOf(a to b, b to a)) jdbc.sql("insert into friendship (user_id, friend_id, since) values (:x, :y, now())").param("x", x).param("y", y).update()
        jdbc.sql("insert into rival (user_id, rival_id, since) values (:a, :b, now())").param("a", a).param("b", b).update()
        importFit(other.accessToken, FitFixtures.activity(FitFixtures.Spec()))
        assertNotNull(fcmMessages.poll(10, TimeUnit.SECONDS), "the rival ran")
    }

    @Test
    fun `changes close together go out as one push, and the next waits for the minimum interval`() {
        val me = register()
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, FCM_OK), me.accessToken)).expect(204)
        val userId = UUID.fromString(me.userId)

        push.changed(userId)
        push.changed(userId)
        push.changed(userId)
        assertNotNull(fcmMessages.poll(10, TimeUnit.SECONDS))
        push.changed(userId)
        assertNull(fcmMessages.poll(2, TimeUnit.SECONDS), "One push for the three; the fourth waits ten minutes")
    }

    @Test
    fun `an address belongs to whoever registered it last, and signing out stops only your own`() {
        val first = register()
        val second = register()
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, APNS_OK), first.accessToken)).expect(204)
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, APNS_OTHER), first.accessToken)).expect(204)
        assertEquals(setOf(APNS_OK, APNS_OTHER), tokens(UUID.fromString(first.userId)))

        // The same phone, signed in to another account.
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, APNS_OK), second.accessToken)).expect(204)
        assertEquals(setOf(APNS_OTHER), tokens(UUID.fromString(first.userId)))
        assertEquals(setOf(APNS_OK), tokens(UUID.fromString(second.userId)))

        // Signing out the first account with that address doesn't touch the second's.
        perform(post(ApiPaths.AUTH_LOGOUT, LogoutRequest(first.refreshToken, pushToken = APNS_OK))).expect(204)
        assertEquals(setOf(APNS_OK), tokens(UUID.fromString(second.userId)), "Not the first account's to remove")
        assertEquals(setOf(APNS_OTHER), tokens(UUID.fromString(first.userId)))
        perform(post(ApiPaths.AUTH_LOGOUT, LogoutRequest(second.refreshToken, pushToken = APNS_OK))).expect(204)
        assertEquals(emptySet(), tokens(UUID.fromString(second.userId)))

        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.IOS, APNS_OK))).expect(401)
    }

    @Test
    fun `an address that isn't one is refused`() {
        val me = register()
        for (bad in listOf(PushDeviceDto(PushPlatform.IOS, "not-hex-at-all-not-hex-at-all-not-hex"), PushDeviceDto(PushPlatform.ANDROID, "short"),
            PushDeviceDto(PushPlatform.ANDROID, "has spaces in it, which no FCM token has"), PushDeviceDto(PushPlatform.ANDROID, "x".repeat(4097)))) {
            val problem = perform(put(ApiPaths.ME_PUSH_DEVICES, bad, me.accessToken)).problem(400)
            assertEquals(ErrorCodes.VALIDATION_FAILED, problem.code)
            assertEquals("token", problem.fieldErrors.single().field)
        }
        assertEquals(emptySet(), tokens(UUID.fromString(me.userId)))
    }

    @Test
    fun `the export lists phones that get pushes, without their addresses`() {
        val me = register()
        perform(put(ApiPaths.ME_PUSH_DEVICES, PushDeviceDto(PushPlatform.ANDROID, FCM_OK), me.accessToken)).expect(204)
        val zip = perform(get(ApiPaths.ME_EXPORT, me.accessToken)).also { it.expect(200) }.response.contentAsByteArray
        val files = buildMap {
            ZipInputStream(ByteArrayInputStream(zip)).use { z -> generateSequence { z.nextEntry }.forEach { put(it.name, z.readAllBytes().decodeToString()) } }
        }
        val export = ContractsJson.decodeFromString(AccountExportDto.serializer(), files.getValue(AccountExportDto.ACCOUNT_FILE))
        assertEquals(PushPlatform.ANDROID, export.pushDevices.single().platform)
        assertFalse(files.values.any { FCM_OK in it }, "The address itself isn't in the export")
    }

    private fun tokens(userId: UUID): Set<String> =
        jdbc.sql("select token from push_device where user_id = :u").param("u", userId).query { rs, _ -> rs.getString("token") }.set()

    private fun org.springframework.test.web.servlet.MvcResult.expect(status: Int) =
        assertEquals(status, response.status, response.contentAsString)

    companion object {
        private const val PROJECT_ID = "fitplatform-test"
        private const val CLIENT_EMAIL = "push@fitplatform-test.iam.gserviceaccount.com"
        private const val ACCESS_TOKEN = "ya29.test-access-token"
        private const val KEY_ID = "ABC123DEFG"
        private const val TEAM_ID = "DEF123GHIJ"
        private const val TOPIC = "io.fitplatform.app"
        private const val FCM_OK = "fcm-ok:APA91bH-test_token.0123456789"
        private const val FCM_GONE = "fcm-gone:APA91bH-test_token.0123456789"
        private val APNS_OK = "a1".repeat(32)
        private val APNS_GONE = "b2".repeat(32)
        private val APNS_OTHER = "c3".repeat(32)

        private val google: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        private val apple: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

        class Received(val path: String, val authorization: String?, val headers: Map<String, String>, val body: JsonObject)

        private val googleSignIns = LinkedBlockingQueue<Map<String, String>>()
        private val fcmMessages = LinkedBlockingQueue<Received>()
        private val apnsRequests = LinkedBlockingQueue<Received>()

        private val server: HttpServer by lazy {
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/token") { exchange ->
                    googleSignIns += form(exchange.requestBody.readAllBytes().decodeToString())
                    exchange.answer(200, """{"access_token":"$ACCESS_TOKEN","expires_in":3599,"token_type":"Bearer"}""")
                }
                createContext("/v1/projects/") { exchange ->
                    val r = exchange.received()
                    fcmMessages += r.copy(body = r.body.getValue("message").jsonObject)
                    if (r.body.getValue("message").jsonObject["token"]?.jsonPrimitive?.content == FCM_GONE) {
                        exchange.answer(404, """{"error":{"code":404,"message":"Requested entity was not found.","status":"NOT_FOUND","details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"UNREGISTERED"}]}}""")
                    } else {
                        exchange.answer(200, """{"name":"projects/$PROJECT_ID/messages/1"}""")
                    }
                }
                createContext("/3/device/") { exchange ->
                    val r = exchange.received()
                    apnsRequests += r
                    if (r.path.endsWith(APNS_GONE)) exchange.answer(410, """{"reason":"Unregistered","timestamp":1700000000000}""")
                    else exchange.answer(200, "")
                }
                start()
            }
        }
        private val standIn: String get() = "http://127.0.0.1:${server.address.port}"

        private fun Received.copy(body: JsonObject) = Received(path, authorization, headers, body)

        private fun HttpExchange.received() = Received(
            requestURI.path,
            requestHeaders.getFirst("Authorization"),
            requestHeaders.entries.associate { (k, v) -> k.lowercase() to v.first() },
            Json.parseToJsonElement(requestBody.readAllBytes().decodeToString()).jsonObject,
        )

        private fun HttpExchange.answer(status: Int, body: String) {
            val bytes = body.encodeToByteArray()
            responseHeaders.add("Content-Type", "application/json")
            sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            responseBody.use { it.write(bytes) }
        }

        private fun form(encoded: String): Map<String, String> = encoded.split('&').filter { it.isNotEmpty() }.associate {
            val (k, v) = (it.split('=', limit = 2) + "").take(2)
            URLDecoder.decode(k, Charsets.UTF_8) to URLDecoder.decode(v, Charsets.UTF_8)
        }

        private fun pem(key: java.security.PrivateKey) =
            "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(key.encoded) + "\n-----END PRIVATE KEY-----\n"

        class Token(val header: JsonObject, val claims: JsonObject)

        /** Checks the signature with [key], then returns the header and claims. */
        fun verifiedClaims(jwt: String, algorithm: String, key: PublicKey): Token {
            val parts = jwt.split('.')
            assertEquals(3, parts.size, jwt)
            val decoder = Base64.getUrlDecoder()
            val valid = Signature.getInstance(algorithm).run {
                initVerify(key)
                update("${parts[0]}.${parts[1]}".toByteArray())
                verify(decoder.decode(parts[2]))
            }
            assertTrue(valid, "Signed with the configured key")
            return Token(
                Json.parseToJsonElement(decoder.decode(parts[0]).decodeToString()).jsonObject,
                Json.parseToJsonElement(decoder.decode(parts[1]).decodeToString()).jsonObject,
            )
        }

        fun eventually(check: () -> Unit) {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (true) {
                try { return check() } catch (e: AssertionError) { if (System.nanoTime() > until) throw e }
                Thread.sleep(50)
            }
        }

        @JvmStatic
        @DynamicPropertySource
        fun pushProperties(registry: DynamicPropertyRegistry) {
            val serviceAccount = buildJsonObject {
                put("type", "service_account")
                put("project_id", PROJECT_ID)
                put("private_key_id", "test")
                put("private_key", pem(google.private))
                put("client_email", CLIENT_EMAIL)
                put("token_uri", "$standIn/token")
            }
            registry.add("fitplatform.push.fcm.credentials-json") { serviceAccount.toString() }
            registry.add("fitplatform.push.fcm.endpoint") { standIn }
            registry.add("fitplatform.push.apns.key-id") { KEY_ID }
            registry.add("fitplatform.push.apns.team-id") { TEAM_ID }
            registry.add("fitplatform.push.apns.key") { pem(apple.private) }
            registry.add("fitplatform.push.apns.endpoint") { standIn }
            registry.add("fitplatform.push.coalesce") { "300ms" }
            registry.add("fitplatform.push.min-interval") { "10m" }
        }
    }
}
