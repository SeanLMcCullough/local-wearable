package io.github.seanlmccullough.localwearable.homeassistant

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.seanlmccullough.localwearable.WearableApp
import java.io.IOException
import java.time.Duration

/**
 * Sends readings Home Assistant hasn't confirmed yet. They stay queued in the database, so an
 * outage only delays them.
 */
class UploadWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val app = context.applicationContext as WearableApp

    override suspend fun doWork(): Result {
        val login = app.login.load() ?: return Result.success()
        login.secrets.forEach(app.log::mask)
        return try {
            val count = upload(login)
            app.log.add("Upload finished: $count readings")
            Result.success(workDataOf(FINISHED_AT to System.currentTimeMillis() / 1000))
        } catch (e: IOException) {
            app.log.add("Upload will retry: ${e.message ?: e.javaClass.simpleName}")
            Result.retry()
        } catch (e: HomeAssistantRefused) {
            app.log.add("Upload stopped: ${e.message}")
            Result.failure(workDataOf(ERROR to e.message))
        }
    }

    private suspend fun upload(login: Login): Int {
        var count = 0
        // Sent even without readings, to update the battery level and last sync time.
        app.dao.ring()?.let { app.homeAssistant.upload(login, it, emptyList()) }
        while (true) {
            val batch = app.dao.waitingForUpload(BATCH)
            if (batch.isEmpty()) break
            for ((ringId, readings) in batch.groupBy { it.ring }) {
                val ring = app.dao.ring(ringId)
                app.homeAssistant.upload(login, ring, readings)
                app.energyUpload.sendDaysOf(login, ring, readings)
                app.dao.markUploaded(readings)
                count += readings.size
            }
        }
        app.energyUpload.sendHistory(login)
        return count
    }

    companion object {
        const val NAME = "upload"
        const val ERROR = "error"
        const val FINISHED_AT = "finishedAt"
        private const val BATCH = 1000

        /** Runs when the phone is online. Replaces any earlier attempt, so a long backoff doesn't delay it. */
        fun enqueue(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<UploadWorker>()
                    .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofSeconds(30))
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
