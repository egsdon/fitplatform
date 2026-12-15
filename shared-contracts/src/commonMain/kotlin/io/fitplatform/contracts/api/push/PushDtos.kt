package io.fitplatform.contracts.api.push

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** Where a push address comes from: Firebase Cloud Messaging on Android, Apple's push service on iOS. */
@Serializable
enum class PushPlatform { ANDROID, IOS }

/**
 * This phone's push address, as Firebase or Apple gave it to the app. Registering it again updates it, and moves it
 * to whoever is signed in now. The server only sends silent messages that tell the app to refresh.
 */
@Serializable
data class PushDeviceDto(val platform: PushPlatform, val token: String) {
    companion object {
        /** Longer than any address Firebase or Apple hands out today. */
        const val MAX_TOKEN_LENGTH = 4096

        /** The data of every message: refresh the way the app does when it opens. */
        const val DATA_KEY = "type"
        const val DATA_SYNC = "sync"
    }
}

/** Stops pushes to this phone, as on signing out. */
@Serializable
data class RemovePushDeviceDto(val token: String)

/** A phone that receives pushes, as the export shows it: never its address. */
@Serializable
data class ExportedPushDeviceDto(val platform: PushPlatform, val registeredAt: Instant, val lastSeenAt: Instant)
