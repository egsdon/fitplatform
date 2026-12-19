package io.fitplatform.backend.push

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/**
 * Silent pushes that tell the app to refresh (docs/06-your-part.md, item 8). Each platform is off until its keys are
 * set; while a platform is off, its phones' push addresses aren't kept. A partial setup fails at startup.
 */
@ConfigurationProperties("fitplatform.push")
data class PushProperties(
    val fcm: Fcm = Fcm(),
    val apns: Apns = Apns(),
    /** Changes within this time go out as one push. */
    val coalesce: Duration = Duration.ofSeconds(30),
    /** At most one push per person in this time. Apple asks for no more than two or three background pushes an hour. */
    val minInterval: Duration = Duration.ofMinutes(20),
    /** A phone that hasn't registered again in this long gets no more pushes, and its address is removed. */
    val staleAfter: Duration = Duration.ofDays(60),
) {
    /** Firebase Cloud Messaging, for Android: a service account's JSON key from the Firebase console. */
    data class Fcm(
        /** Path to the key file. */
        val credentialsFile: String = "",
        /** Or the key file's contents, for hosts that only take environment variables. */
        val credentialsJson: String = "",
        val endpoint: String = "https://fcm.googleapis.com",
    ) {
        val configured: Boolean get() = credentialsFile.isNotBlank() || credentialsJson.isNotBlank()
    }

    /** Apple Push Notification service, for iOS: a token signing key (.p8) from the Apple Developer account. */
    data class Apns(
        /** The key's 10-character id. */
        val keyId: String = "",
        /** The developer account's 10-character team id. */
        val teamId: String = "",
        /** Path to the .p8 file. */
        val keyFile: String = "",
        /** Or the .p8 file's contents. */
        val key: String = "",
        /** The app's bundle id. */
        val topic: String = "io.fitplatform.app",
        /** PRODUCTION for TestFlight and App Store builds; SANDBOX for builds run from Xcode. */
        val environment: ApnsEnvironment = ApnsEnvironment.PRODUCTION,
        /** Overrides Apple's server, for tests. */
        val endpoint: String = "",
    ) {
        val configured: Boolean get() = keyId.isNotBlank() && teamId.isNotBlank() && (keyFile.isNotBlank() || key.isNotBlank())
        val anySet: Boolean get() = listOf(keyId, teamId, keyFile, key).any { it.isNotBlank() }

        val host: String
            get() = endpoint.ifBlank {
                if (environment == ApnsEnvironment.PRODUCTION) "https://api.push.apple.com" else "https://api.sandbox.push.apple.com"
            }
    }
}

enum class ApnsEnvironment { PRODUCTION, SANDBOX }
