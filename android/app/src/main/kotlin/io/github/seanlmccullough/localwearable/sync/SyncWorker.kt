package io.github.seanlmccullough.localwearable.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class SyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val app = context.applicationContext as WearableApp

    override suspend fun doWork(): Result {
        val error =
            try {
                // The ring accepts one connection, so background and manual syncs take turns.
                oneAtATime.withLock { sync() }
            } catch (e: IOException) {
                e.message
            } catch (_: SecurityException) {
                "Allow nearby devices for this app in Android settings"
            }
        app.log.add("Sync finished: ${error ?: "ok"}")
        return if (error == null) Result.success() else Result.failure(workDataOf(ERROR to error))
    }

    private suspend fun sync(): String? {
        val ring = app.dao.ring() ?: return null
        app.log.mask(ring.address)
        app.log.add("Sync started, ${if (NOW in tags) "manual" else "background"}, try ${runAttemptCount + 1}")
        val lastHeartRate = app.dao.latestAt(ring.address, Metric.HEART_RATE)?.let(Instant::ofEpochSecond)
        val result =
            app.connector.connect(ring.address).use { link ->
                RingSession(link, ring, lastHeartRate, Instant.now(), ZoneId.systemDefault(), app.log::add).run()
            }
        app.dao.save(result.ring, result.readings)
        return result.error
    }

    companion object {
        private const val PERIODIC = "sync"
        const val NOW = "sync-now"
        const val ERROR = "error"
        private val oneAtATime = Mutex()

        private val INTERVAL = Duration.ofMinutes(15) // the shortest Android allows

        /** The first background sync waits one interval, because pairing also syncs straight away. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(INTERVAL).setInitialDelay(INTERVAL).build()
            WorkManager
                .getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun syncNow(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .addTag(NOW)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
        }
    }
}
