package io.fitplatform.backend.plus

import io.fitplatform.backend.push.FcmSender
import io.fitplatform.backend.push.GoogleAccess
import io.fitplatform.contracts.api.plus.PlusPlan
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.GeneralSecurityException
import java.security.Signature
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.time.Clock
import java.time.Duration
import java.util.Base64
import java.util.Date
import java.util.UUID
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

/** FitPlatform Plus. Until [required] is set, everyone has everything and nobody can pay. */
@ConfigurationProperties("fitplatform.plus")
data class PlusProperties(
    val required: Boolean = false,
    /** A service account's JSON key that may see this app's subscriptions in the Play Console: a path, or its contents. */
    val googleCredentialsFile: String = "",
    val googleCredentialsJson: String = "",
    val googleEndpoint: String = "https://androidpublisher.googleapis.com",
    val app: String = "io.fitplatform.app",
    /** Also takes purchases made with Apple's test accounts. */
    val appleSandbox: Boolean = false,
) {
    val google: Boolean get() = googleCredentialsFile.isNotBlank() || googleCredentialsJson.isNotBlank()
}

/** What a store says about a subscription. [proof] stays the same as it renews. */
data class Subscription(val proof: String, val until: Instant, val plan: PlusPlan, val trial: Boolean = false)

/** It isn't one of ours, isn't this account's, or doesn't count any more. */
class PurchaseRefused(message: String) : RuntimeException(message)

class StoreUnavailable(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Google Play: asked about each purchase with the token the phone got (purchases.subscriptionsv2). */
@Component
class GooglePlay(private val props: PlusProperties, clock: Clock) {
    private val access: GoogleAccess? = if (!props.google) null else {
        val json = props.googleCredentialsJson.ifBlank { Files.readString(Path.of(props.googleCredentialsFile)) }
        GoogleAccess(FcmSender.ServiceAccount.parse(json), "https://www.googleapis.com/auth/androidpublisher", clock)
    }
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    fun check(token: String, account: UUID): Subscription {
        val app = "${props.googleEndpoint.trimEnd('/')}/androidpublisher/v3/applications/${props.app}/purchases"
        val coded = URLEncoder.encode(token, Charsets.UTF_8)
        val answer = ask(HttpRequest.newBuilder(URI.create("$app/subscriptionsv2/tokens/$coded")).GET())
        if (answer.statusCode() in listOf(400, 404, 410)) throw PurchaseRefused("Google doesn't know this purchase")
        if (answer.statusCode() != 200) throw StoreUnavailable("Google Play answered HTTP ${answer.statusCode()}")
        val said = Json.parseToJsonElement(answer.body()).jsonObject
        if (said.text("subscriptionState") !in COUNTS) throw PurchaseRefused("This subscription is over, or isn't paid yet")
        if (said["externalAccountIdentifiers"]?.jsonObject?.text("obfuscatedExternalAccountId") != account.toString()) throw PurchaseRefused("Bought for another account")
        val item = said["lineItems"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { PlusPlan.of(it.text("productId")) != null } ?: throw PurchaseRefused("Not a purchase of Plus")
        val plan = PlusPlan.of(item.text("productId"))!!
        val until = item.text("expiryTime")?.let(Instant::parse) ?: throw PurchaseRefused("It has no end")
        // Google gives the money back after three days when nobody says the purchase arrived.
        if (said.text("acknowledgementState") == "ACKNOWLEDGEMENT_STATE_PENDING") {
            val done = ask(HttpRequest.newBuilder(URI.create("$app/subscriptions/${plan.product}/tokens/$coded:acknowledge")).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}")))
            if (done.statusCode() !in 200..299) throw StoreUnavailable("Google Play didn't take the acknowledgement: HTTP ${done.statusCode()}")
        }
        return Subscription(token, until, plan, trial = item["offerPhase"]?.jsonObject?.containsKey("freeTrial") == true)
    }

    private fun ask(request: HttpRequest.Builder): HttpResponse<String> {
        val access = access ?: throw StoreUnavailable("Google Play isn't set up on this server")
        try {
            val answer = http.send(request.timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer ${access.token()}").build(), HttpResponse.BodyHandlers.ofString())
            if (answer.statusCode() == 401) access.forget()
            return answer
        } catch (e: IOException) {
            throw StoreUnavailable("Google Play can't be reached", e)
        } catch (e: IllegalStateException) {
            throw StoreUnavailable("Google didn't sign this server in", e)
        }
    }

    private companion object {
        /** Cancelled ones count to the end of what was paid. */
        val COUNTS = listOf("SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED")
    }
}

/** The App Store: a StoreKit 2 transaction is signed by Apple, so it is checked here without asking anyone. */
class AppStore(private val app: String, private val sandbox: Boolean, private val root: X509Certificate, private val clock: Clock) {
    fun check(signed: String, account: UUID): Subscription {
        val parts = signed.split('.')
        if (parts.size != 3) throw PurchaseRefused("Not a signed transaction")
        val said = try {
            val header = Json.parseToJsonElement(text(parts[0])).jsonObject
            if (header.text("alg") != "ES256") throw PurchaseRefused("Signed in another way")
            val chain = header["x5c"]?.jsonArray?.map { certificate(Base64.getDecoder().decode(it.jsonPrimitive.content)) }.orEmpty()
            val body = Json.parseToJsonElement(text(parts[1])).jsonObject
            trust(chain, body.number("signedDate") ?: clock.millis())
            val good = Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initVerify(chain.first().publicKey)
                update("${parts[0]}.${parts[1]}".toByteArray())
                verify(Base64.getUrlDecoder().decode(parts[2]))
            }
            if (!good) throw PurchaseRefused("The signature is wrong")
            body
        } catch (e: GeneralSecurityException) {
            throw PurchaseRefused("Not signed by Apple: ${e.message}")
        } catch (e: IllegalArgumentException) { // no JSON, no Base64
            throw PurchaseRefused("Not a signed transaction")
        }
        val where = said.text("environment")
        if (where != "Production" && !(sandbox && where == "Sandbox")) throw PurchaseRefused("Made in the store's $where")
        val plan = PlusPlan.of(said.text("productId"))
        if (said.text("bundleId") != app || plan == null) throw PurchaseRefused("Not a purchase of Plus")
        if (!said.text("appAccountToken").equals(account.toString(), ignoreCase = true)) throw PurchaseRefused("Bought for another account")
        if (said.number("revocationDate") != null) throw PurchaseRefused("Apple gave the money back")
        val until = said.number("expiresDate") ?: throw PurchaseRefused("It has no end")
        return Subscription(said.text("originalTransactionId") ?: throw PurchaseRefused("It has no id"), Instant.fromEpochMilliseconds(until), plan, trial = said.text("offerDiscountType") == "FREE_TRIAL")
    }

    /** Leaf, Apple's intermediate and root, each made for this: an ordinary certificate of Apple's isn't enough. */
    private fun trust(chain: List<X509Certificate>, at: Long) {
        if (chain.size != 3 || !chain[2].encoded.contentEquals(root.encoded)) throw PurchaseRefused("Not signed by Apple")
        if (chain[0].getExtensionValue(LEAF) == null || chain[1].getExtensionValue(MIDDLE) == null) throw PurchaseRefused("Not signed by the App Store")
        val rules = PKIXParameters(setOf(TrustAnchor(root, null))).apply {
            isRevocationEnabled = false
            date = Date(at)
        }
        CertPathValidator.getInstance("PKIX").validate(CertificateFactory.getInstance("X.509").generateCertPath(chain.take(2)), rules)
    }

    private fun text(part: String) = Base64.getUrlDecoder().decode(part).decodeToString()

    companion object {
        private const val LEAF = "1.2.840.113635.100.6.11.1"
        private const val MIDDLE = "1.2.840.113635.100.6.2.1"

        /** Apple Root CA - G3, from https://www.apple.com/certificateauthority/. */
        fun appleRoot(): X509Certificate = certificate(AppStore::class.java.getResourceAsStream("/AppleRootCA-G3.cer")!!.use { it.readBytes() })

        fun certificate(bytes: ByteArray) = CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream()) as X509Certificate
    }
}

private fun JsonObject.text(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull
private fun JsonObject.number(name: String): Long? = this[name]?.jsonPrimitive?.longOrNull
