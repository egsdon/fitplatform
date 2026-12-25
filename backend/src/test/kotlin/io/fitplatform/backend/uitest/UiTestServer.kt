package io.fitplatform.backend.uitest

import io.fitplatform.backend.account.AccountService
import io.fitplatform.backend.streets.FakeStreets
import io.fitplatform.contracts.api.account.Terms
import io.fitplatform.backend.FakeSmtp
import io.fitplatform.backend.FitPlatformApplication
import io.fitplatform.backend.activity.ActivityImportService
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.springframework.beans.factory.config.BeanDefinitionCustomizer
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.support.GenericApplicationContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import java.util.function.Supplier

/**
 * The backend the UI smoke tests sign in to: the real application on a throwaway embedded PostgreSQL,
 * holding one account and one activity. Used by the Android emulator test and the iOS simulator test,
 * locally and in CI. Run it with `./gradlew :backend:uiTestServer` (port 8080; set PORT to change it).
 *
 * With STORE=1 it holds the made-up runners of the stores' pictures instead ([StoreTown]).
 * With CODES=1 it confirms emails, as a server with a mail account does, and prints each code instead of sending it.
 *
 * The account below is test data only. The same values are in the two smoke tests:
 * mobile/androidApp/src/androidTest/.../SmokeTest.kt and mobile/iosApp/iosAppUITests/SmokeUITests.swift.
 */
object UiTestAccount {
    const val EMAIL = "robin@fitplatform.test"
    const val PASSWORD = "smoke-test-password"
    const val DISPLAY_NAME = "Robin Tester"
    const val TIMEZONE = "Europe/Rome"
}

fun main() {
    val store = System.getenv("STORE") != null
    val clock = TravelClock()
    val postgres = EmbeddedPostgres.builder().start()
    val jwtSecret = Base64.getEncoder().encodeToString(ByteArray(48).also(SecureRandom()::nextBytes))
    // As command-line arguments: they take precedence over application.yml and the environment.
    val settings = mapOf(
        "server.port" to (System.getenv("PORT") ?: "8080"),
        "spring.datasource.url" to postgres.getJdbcUrl("postgres", "postgres"),
        "spring.datasource.username" to "postgres",
        "spring.datasource.password" to "postgres",
        "fitplatform.security.jwt-secret" to jwtSecret,
        "fitplatform.storage.local-dir" to Files.createTempDirectory("fitplatform-uitest-blobs").toString(),
    ) + (if (store) emptyMap() else mapOf("fitplatform.streets.base-url" to FakeStreets.url)) + if (System.getenv("CODES") == null) emptyMap() else mapOf(
        "fitplatform.mail.host" to "127.0.0.1",
        "fitplatform.mail.port" to FakeSmtp.port.toString(),
        "fitplatform.mail.from" to "app@fitplatform.test",
        "fitplatform.mail.starttls" to "false",
    )
    val context = SpringApplicationBuilder(FitPlatformApplication::class.java)
        .initializers({ (it as GenericApplicationContext).registerBean("travelClock", Clock::class.java, Supplier { clock }, BeanDefinitionCustomizer { bean -> bean.isPrimary = store }) })
        .run(*settings.map { (key, value) -> "--$key=$value" }.toTypedArray())
    val port = (context as WebServerApplicationContext).webServer!!.port

    // Seed: the account through the real API, then the generated interval run through the import service.
    fun register(code: String?, email: String = UiTestAccount.EMAIL, name: String = UiTestAccount.DISPLAY_NAME) = HttpClient.newHttpClient().send(
        HttpRequest.newBuilder(URI("http://localhost:$port${ApiPaths.AUTH_REGISTER}"))
            .header("Content-Type", "application/json")
            .header(ApiPaths.HEADER_IDEMPOTENCY_KEY, UUID.randomUUID().toString())
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    ContractsJson.encodeToString(
                        RegisterRequest.serializer(),
                        RegisterRequest(email, UiTestAccount.PASSWORD, name, UiTestAccount.TIMEZONE, emailCode = code),
                    ),
                ),
            )
            .build(),
        HttpResponse.BodyHandlers.ofString(),
    )
    val first = register(null)
    val register = if (first.statusCode() == 403) register(FakeSmtp.code(UiTestAccount.EMAIL)) else first
    check(register.statusCode() == 201) { "Registering the test account failed: ${register.statusCode()} ${register.body()}" }
    val userId = UUID.fromString(ContractsJson.decodeFromString(TokenResponse.serializer(), register.body()).userId)
    // As someone who has used the app for a while; new accounts are asked.
    context.getBean(AccountService::class.java).agree(userId, Terms.VERSION)
    if (store) {
        val others = listOf("Mila" to 3.1, "Jonas" to 3.35, "Ines" to 2.8, "Theo" to 2.95).map { (name, mps) ->
            val answer = register(null, "${name.lowercase()}@fitplatform.test", name)
            check(answer.statusCode() == 201) { answer.body() }
            val id = UUID.fromString(ContractsJson.decodeFromString(TokenResponse.serializer(), answer.body()).userId)
            context.getBean(AccountService::class.java).agree(id, Terms.VERSION)
            id to mps
        }
        StoreTown(context, clock).fill(userId, others)
        println("UI test server ready on port $port: the stores' town")
        return
    }
    // Two days ago, so the list shows it as a recent run whatever day the tests run.
    val run = FitFixtures.intervalRun(start = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS))
    val imported = context.getBean(ActivityImportService::class.java).import(userId, "interval-run.fit", run)

    if (System.getenv("CODES") != null) {
        Thread.ofVirtual().start {
            var seen = 1
            while (true) {
                while (seen < FakeSmtp.mails.size) FakeSmtp.mails[seen++].let { println("CODE ${it.to} ${FakeSmtp.code(it.to)}") }
                Thread.sleep(200)
            }
        }
    }
    println("UI test server ready on port $port: ${UiTestAccount.EMAIL}, $imported")
}
