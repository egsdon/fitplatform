package io.fitplatform.android

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.fitplatform.shared.reminders.BackgroundCheck
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext

/**
 * The check in the background ([BackgroundCheck]): about every half hour with a connection, also with the app
 * closed and after a restart. Android picks the moment and may wait longer when the battery is low.
 */
class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        withTimeoutOrNull(3.minutes) { GlobalContext.get().get<BackgroundCheck>().run() }
        return Result.success()
    }

    companion object {
        private const val NAME = "background-check"

        /** An earlier one goes on in its rhythm: the quarter hour, the shortest Android allows, doesn't start again with each start of the app. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
