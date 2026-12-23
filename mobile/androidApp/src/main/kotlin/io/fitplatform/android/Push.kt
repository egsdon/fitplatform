package io.fitplatform.android

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.data.push.PushHandler
import io.fitplatform.shared.reminders.BackgroundCheck
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject
import org.koin.core.context.GlobalContext
import kotlin.time.Duration.Companion.seconds

/** Firebase Cloud Messaging, set up from the build's settings; nothing happens on a build without them. */
object AndroidPush {
    val configured: Boolean get() = BuildConfig.FIREBASE_APP_ID.isNotEmpty()

    fun start(context: Context) {
        if (!configured) return
        val options = FirebaseOptions.Builder()
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
            .build()
        if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context, options)
        val push = GlobalContext.get().get<PushHandler>()
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener(push::tokenReceived)
            .addOnFailureListener { Log.w("Push", "No push address from Firebase; the app refreshes when opened", it) }
    }
}

/** Firebase hands over a new push address, or a push that says to refresh. */
class FitMessagingService : FirebaseMessagingService() {
    private val push: PushHandler by inject()
    private val check: BackgroundCheck by inject()

    override fun onNewToken(token: String) = push.tokenReceived(token)

    /** Runs on a background thread, which Firebase gives about 20 seconds. What is new gets its note at once. */
    override fun onMessageReceived(message: RemoteMessage) {
        runBlocking { withTimeoutOrNull(15.seconds) { push.received(message.data[PushDeviceDto.DATA_KEY]); check.run() } }
    }
}
