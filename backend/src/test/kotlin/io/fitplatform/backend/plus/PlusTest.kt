package io.fitplatform.backend.plus

import com.sun.net.httpserver.HttpServer
import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.put
import io.fitplatform.backend.streets.StreetsService
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.friends.GhostDto
import io.fitplatform.contracts.api.friends.LiveUpdateRequest
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusGiftRequest
import io.fitplatform.contracts.api.plus.PlusPlan
import io.fitplatform.contracts.api.plus.PlusPurchaseRequest
import io.fitplatform.contracts.api.plus.PlusStore
import io.fitplatform.contracts.api.rank.TownRankDto
import io.fitplatform.contracts.api.rank.TownRankRequest
import io.fitplatform.contracts.api.streets.RunStreetsDto
import io.fitplatform.contracts.api.streets.StreetRoutesDto
import io.fitplatform.contracts.api.streets.StreetSharingRequest
import io.fitplatform.contracts.api.streets.StreetsStatus
import io.fitplatform.contracts.api.streets.TownStreetsDto
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.time.Clock
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

/** Plus on a server that asks for it, against a stand-in for Google Play. */
class PlusTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcClient
    @Autowired private lateinit var streets: StreetsService

    private fun plus(who: TokenResponse) = perform(get(ApiPaths.ME_PLUS, who.accessToken)).decode<PlusDto>()
    private fun buy(who: TokenResponse, token: String) = perform(post(ApiPaths.ME_PLUS, PlusPurchaseRequest(PlusStore.GOOGLE, token), who.accessToken))
    private val now get() = kotlin.time.Clock.System.now()

    @Test
    fun `a purchase unlocks for its own account until it ends, and renews`() {
        val me = register()
        val other = register()
        assertEquals(PlusDto(active = false, account = me.userId), plus(me))
        val run = importFit(me.accessToken, FitFixtures.activity())
        assertEquals(ErrorCodes.PLUS_NEEDED, perform(get(ApiPaths.activityGhost(run), me.accessToken)).problem(402).code)
        val live = LiveUpdateRequest(now, 100.0, 30)
        perform(post(ApiPaths.FRIENDS_LIVE, live, me.accessToken)).problem(402)

        val token = "bought-${me.userId}"
        assertEquals(ErrorCodes.PURCHASE_REFUSED, buy(me, token).problem(422).code)
        sold[token] = Sale(me.userId, now + 30.days)
        buy(other, token).problem(422)
        assertFalse(plus(other).active)
        val bought = buy(me, token).decode<PlusDto>()
        assertTrue(bought.active && !bought.free && bought.store == PlusStore.GOOGLE)
        assertTrue(sold.getValue(token).acknowledged)
        val g = perform(get(ApiPaths.activityGhost(run), me.accessToken)).decode<GhostDto>()
        assertEquals(1560.0, g.seconds.last().toDouble(), 5.0, "from door to door, the pause left out")
        assertEquals(200, perform(post(ApiPaths.FRIENDS_LIVE, live, me.accessToken)).response.status)

        // The end came: Google is asked again, once an hour.
        fun age(until: Instant, checked: Instant) = jdbc.sql("update plus set until = cast(:t as timestamptz), checked_at = cast(:c as timestamptz) where user_id = :u")
            .param("t", until.toString()).param("c", checked.toString()).param("u", UUID.fromString(me.userId)).update()
        age(now - 1.days, now - 1.days)
        assertTrue(plus(me).active, "it was renewed")
        sold[token] = Sale(me.userId, now - 1.days, "SUBSCRIPTION_STATE_EXPIRED")
        age(now + 5.days, now - 2.days)
        assertFalse(plus(me).active, "money back, found out the next day")
        perform(get(ApiPaths.activityGhost(run), me.accessToken)).problem(402)
        // Cancelled counts to the end of what was paid; on hold doesn't.
        sold[token] = Sale(me.userId, now + 3.days, "SUBSCRIPTION_STATE_CANCELED")
        assertTrue(buy(me, token).decode<PlusDto>().active)
        sold[token] = Sale(me.userId, now + 3.days, "SUBSCRIPTION_STATE_ON_HOLD")
        buy(me, token).problem(422)
        // A year, and something else of ours that isn't Plus.
        sold["$token-year"] = Sale(me.userId, now + 365.days, product = "plus_yearly")
        assertTrue(buy(me, "$token-year").decode<PlusDto>().until!! > now + 360.days)
        assertTrue(sold.getValue("$token-year").acknowledged)
        assertEquals("plus_yearly", jdbc.sql("select product from plus where user_id = :u").param("u", UUID.fromString(me.userId)).query(String::class.java).single())
        sold["$token-other"] = Sale(me.userId, now + 400.days, product = "other")
        buy(me, "$token-other").problem(422)
        // Nothing Apple signed.
        perform(post(ApiPaths.ME_PLUS, PlusPurchaseRequest(PlusStore.APPLE, "a.b.c"), me.accessToken)).problem(422)
    }

    @Test
    fun `your own town is free, and to hold its streets, town runs and its ranking are part of Plus`() {
        jdbc.sql("delete from town_streets").update()
        jdbc.sql("update user_profile set share_streets = false, share_rank = false").update() // others' tests run in the same town
        val ana = register(displayName = "Ana")
        val ben = register(displayName = "Ben")
        fun town(who: TokenResponse) = perform(get(ApiPaths.STREETS, who.accessToken)).decode<TownStreetsDto>()
        fun play(who: TokenResponse, on: Boolean) = perform(put(ApiPaths.STREETS_SHARING, StreetSharingRequest(on), who.accessToken))
        fun rank(who: TokenResponse, on: Boolean) = perform(put(ApiPaths.RANK_TOWN, TownRankRequest(on), who.accessToken))
        fun pay(who: TokenResponse) {
            sold["town-${who.userId}"] = Sale(who.userId, now + 30.days)
            assertTrue(buy(who, "town-${who.userId}").decode<PlusDto>().active)
        }
        val (run) = listOf(ana, ben).map { importFit(it.accessToken, FitFixtures.activity(FitFixtures.Spec(start = (now - 2.days).toJavaInstant()))) }
        town(ana)
        streets.lookUp(now + 1.minutes)

        val free = town(ana)
        assertEquals(StreetsStatus.READY, free.status)
        assertTrue(free.ranM > 5_000 && free.ran.isNotEmpty() && free.streetsRan == 1, "her own town stays")
        assertNull(free.territory)
        val name = "Street 1"
        for (request in listOf(get(ApiPaths.STREET_ROUTES, ana.accessToken).param("meters", "8000"), get(ApiPaths.STREET, ana.accessToken).param("name", name), get(ApiPaths.RANK_TOWN, ana.accessToken))) {
            assertEquals(ErrorCodes.PLUS_NEEDED, perform(request).problem(402).code)
        }
        play(ana, true).problem(402)
        rank(ana, true).problem(402)
        assertEquals(RunStreetsDto(), perform(get(ApiPaths.runStreets(run), ana.accessToken)).decode<RunStreetsDto>(), "the page after a run has nothing to tell about it")

        pay(ana)
        pay(ben)
        assertEquals(1, town(ana).territory!!.streets, "what she ran before counts at once")
        assertTrue(perform(get(ApiPaths.STREET_ROUTES, ana.accessToken).param("meters", "8000")).decode<StreetRoutesDto>().routes.isNotEmpty())
        for (who in listOf(ana, ben)) {
            play(who, true).decode<TownStreetsDto>()
            rank(who, true).decode<TownRankDto>()
        }
        fun others() = town(ana).territory!!.others.map { it.name } to perform(get(ApiPaths.RANK_TOWN, ana.accessToken)).decode<TownRankDto>().runners.map { it.name }.sorted()
        assertEquals(listOf("Ben") to listOf("Ana", "Ben"), others())

        // Ben stops paying: he holds nothing against her any more, and can still leave.
        sold["town-${ben.userId}"] = Sale(ben.userId, now - 1.days, "SUBSCRIPTION_STATE_EXPIRED")
        jdbc.sql("update plus set until = now() - interval '1 day', checked_at = now() where user_id = :u").param("u", UUID.fromString(ben.userId)).update()
        assertEquals(emptyList<String>() to listOf("Ana"), others())
        assertNull(play(ben, false).decode<TownStreetsDto>().territory)
        assertEquals(TownRankDto(), rank(ben, false).decode<TownRankDto>())
    }

    @Test
    fun `whoever pays gives a friend who never had it a month, one a month`() {
        val me = register(displayName = "Giver")
        val a = register()
        val b = register()
        val stranger = register()
        for (f in listOf(a, b)) for ((x, y) in listOf(me to f, f to me)) {
            jdbc.sql("insert into friendship (user_id, friend_id, since) values (:x, :y, now())").param("x", UUID.fromString(x.userId)).param("y", UUID.fromString(y.userId)).update()
        }
        fun give(to: TokenResponse) = perform(post(ApiPaths.ME_PLUS_GIFTS, PlusGiftRequest(to.userId), me.accessToken))
        give(a).problem(409)
        // Not from a free trial.
        val token = "giver-${me.userId}"
        sold[token] = Sale(me.userId, now + 14.days, trial = true)
        assertTrue(buy(me, token).decode<PlusDto>().let { it.trial && it.giveTo.isEmpty() })
        sold[token] = Sale(me.userId, now + 45.days)
        assertEquals(setOf(a.userId, b.userId), buy(me, token).decode<PlusDto>().let { assertFalse(it.trial); it.giveTo.toSet() })
        give(stranger).problem(409)
        assertEquals(emptyList(), give(a).decode<PlusDto>().giveTo)
        plus(a).let {
            assertTrue(it.active && !it.free && it.giveTo.isEmpty())
            assertEquals("Giver", it.giftFrom)
            assertTrue(it.until!! > now + 29.days)
        }
        give(b).problem(409)
        // A month later the other one can have it, and the first never again.
        jdbc.sql("update plus_gift set at = at - interval '31 days' where giver_id = :u").param("u", UUID.fromString(me.userId)).update()
        assertEquals(listOf(b.userId), plus(me).giveTo)
    }

    @Test
    fun `Apple's transactions count when Apple's chain signed them, for the account that paid`() {
        val account = UUID.randomUUID()
        val (chain, key) = chain("1.2.840.113635.100.6.11.1", "1.2.840.113635.100.6.2.1")
        val store = AppStore("io.fitplatform.app", sandbox = false, root = chain.last(), clock = Clock.systemUTC())
        val until = (now + 30.days).toEpochMilliseconds()
        fun signed(certs: List<X509Certificate> = chain, by: PrivateKey = key, more: String = "", environment: String = "Production", product: String = PlusPlan.MONTHLY.product, who: UUID = account): String {
            val b64 = Base64.getUrlEncoder().withoutPadding()
            val header = """{"alg":"ES256","x5c":[${certs.joinToString(",") { "\"" + Base64.getEncoder().encodeToString(it.encoded) + "\"" }}]}"""
            val body = """{"originalTransactionId":"200","bundleId":"io.fitplatform.app","productId":"$product","appAccountToken":"$who","expiresDate":$until,"signedDate":${now.toEpochMilliseconds()},"environment":"$environment"$more}"""
            val input = b64.encodeToString(header.toByteArray()) + "." + b64.encodeToString(body.toByteArray())
            val signature = Signature.getInstance("SHA256withECDSAinP1363Format").run { initSign(by); update(input.toByteArray()); sign() }
            return input + "." + b64.encodeToString(signature)
        }
        assertEquals(Subscription("200", Instant.fromEpochMilliseconds(until), PlusPlan.MONTHLY), store.check(signed(), account))
        assertEquals(PlusPlan.YEARLY, store.check(signed(product = "plus_yearly"), account).plan)
        assertTrue(store.check(signed(more = ""","offerType":1,"offerDiscountType":"FREE_TRIAL""""), account).trial)
        fun refuses(text: String) = assertFailsWith<PurchaseRefused> { store.check(text, account) }
        refuses(signed(who = UUID.randomUUID()))
        refuses(signed(product = "other"))
        refuses(signed(environment = "Sandbox"))
        refuses(signed(more = ""","revocationDate":1"""))
        refuses(signed(by = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair().private))
        refuses(signed().let { it.substringBeforeLast('.') + "." + "A".repeat(86) })
        refuses(signed(certs = chain.take(1)))
        // Someone else's whole chain, and Apple's root over certificates made for something else.
        val (theirs, theirKey) = chain("1.2.840.113635.100.6.11.1", "1.2.840.113635.100.6.2.1")
        refuses(signed(theirs, theirKey))
        refuses(signed(theirs.take(2) + chain.last(), theirKey))
        val (plain, plainKey) = chain(null, null)
        assertFailsWith<PurchaseRefused> { AppStore("io.fitplatform.app", false, plain.last(), Clock.systemUTC()).check(signed(plain, plainKey), account) }
        refuses("nonsense")
        assertTrue("Apple Root CA - G3" in AppStore.appleRoot().subjectX500Principal.name)
    }

    /** Leaf, middle and root, made with the JDK's keytool. */
    private fun chain(leaf: String?, middle: String?): Pair<List<X509Certificate>, PrivateKey> {
        val file = Files.createTempDirectory("chain").resolve("keys.p12")
        fun make(name: String, vararg more: String) {
            val tool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString()
            val p = ProcessBuilder(listOf(tool, "-genkeypair", "-alias", name, "-dname", "CN=$name", "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "30", "-keystore", file.toString(), "-storepass", "changeit") + more).redirectErrorStream(true).start()
            val said = p.inputStream.readBytes().decodeToString()
            check(p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0) { said }
        }
        make("root", "-ext", "bc:c")
        make("middle", "-signer", "root", "-ext", "bc:c", *(if (middle == null) emptyArray() else arrayOf("-ext", "$middle=05:00")))
        make("leaf", "-signer", "middle", *(if (leaf == null) emptyArray() else arrayOf("-ext", "$leaf=05:00")))
        val keys = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(file).use { load(it, "changeit".toCharArray()) } }
        return listOf("leaf", "middle", "root").map { keys.getCertificate(it) as X509Certificate } to keys.getKey("leaf", "changeit".toCharArray()) as PrivateKey
    }

    private class Sale(val account: String, val until: Instant, val state: String = "SUBSCRIPTION_STATE_ACTIVE", val product: String = "plus_monthly", val trial: Boolean = false) {
        @Volatile var acknowledged = false
    }

    companion object {
        private val sold = ConcurrentHashMap<String, Sale>()
        private val server: HttpServer by lazy {
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { x ->
                    val path = x.requestURI.path
                    val base = "/androidpublisher/v3/applications/io.fitplatform.app/purchases"
                    val (status, body) = when {
                        path == "/token" -> 200 to """{"access_token":"let-me-in","expires_in":3600}"""
                        x.requestHeaders.getFirst("Authorization") != "Bearer let-me-in" -> 401 to "{}"
                        path.startsWith("$base/subscriptionsv2/tokens/") -> sold[path.substringAfterLast('/')]?.let { s ->
                            200 to """{"subscriptionState":"${s.state}","acknowledgementState":"ACKNOWLEDGEMENT_STATE_${if (s.acknowledged) "ACKNOWLEDGED" else "PENDING"}",
                                "externalAccountIdentifiers":{"obfuscatedExternalAccountId":"${s.account}"},"lineItems":[{"productId":"${s.product}","offerPhase":{"${if (s.trial) "freeTrial" else "basePrice"}":{}},"expiryTime":"${s.until}"}]}"""
                        } ?: (404 to "{}")
                        path.startsWith("$base/subscriptions/") && path.endsWith(":acknowledge") -> {
                            val sale = sold.getValue(path.substringAfterLast('/').removeSuffix(":acknowledge"))
                            check(path.startsWith("$base/subscriptions/${sale.product}/tokens/"))
                            sale.acknowledged = true
                            200 to "{}"
                        }
                        else -> 500 to "{}"
                    }
                    val bytes = body.toByteArray()
                    x.sendResponseHeaders(status, bytes.size.toLong())
                    x.responseBody.use { it.write(bytes) }
                }
                start()
            }
        }

        @JvmStatic
        @DynamicPropertySource
        fun store(registry: DynamicPropertyRegistry) {
            registry.add("fitplatform.plus.required") { "true" }
            val url = "http://127.0.0.1:${server.address.port}"
            registry.add("fitplatform.plus.google-endpoint") { url }
            registry.add("fitplatform.plus.google-credentials-json") {
                val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private
                val pem = "-----BEGIN PRIVATE KEY-----\\n${Base64.getEncoder().encodeToString(key.encoded)}\\n-----END PRIVATE KEY-----"
                """{"type":"service_account","project_id":"test","client_email":"plus@example.com","private_key":"$pem","token_uri":"$url/token"}"""
            }
        }
    }
}
