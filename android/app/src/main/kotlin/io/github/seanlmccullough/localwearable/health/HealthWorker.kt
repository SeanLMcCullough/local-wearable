package io.github.seanlmccullough.localwearable.health

import android.content.Context
import android.os.RemoteException
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.seanlmccullough.localwearable.WearableApp
import java.io.IOException
import java.time.Duration

/** Copies readings that Health Connect doesn't have yet. Does nothing unless the person allows it. */
class HealthWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val app = context.applicationContext as WearableApp

    override suspend fun doWork(): Result =
        try {
            val count = share()
            if (count > 0) app.log.add("Health Connect: shared $count readings")
            Result.success()
        } catch (e: IOException) {
            retry(e)
        } catch (e: RemoteException) {
            retry(e)
        } catch (e: IllegalStateException) {
            retry(e) // Includes being asked to slow down.
        } catch (e: SecurityException) {
            // Permission was withdrawn partway through. The rest stays queued in case it returns.
            app.log.add("Health Connect: ${e.message}")
            Result.success()
        }

    private fun retry(error: Exception): Result {
        app.log.add("Health Connect will retry: ${error.message ?: error.javaClass.simpleName}")
        return Result.retry()
    }

    private suspend fun share(): Int {
        val metrics = app.health.sharedMetrics()
        var count = 0
        while (metrics.isNotEmpty()) {
            val batch = app.dao.waitingForHealth(metrics, BATCH)
            if (batch.isEmpty()) break
            app.health.write(batch)
            app.dao.markInHealth(batch)
            count += batch.size
        }
        return count
    }

    companion object {
        private const val NAME = "health"

        /** Health Connect takes at most 1000 at a time. */
        private const val BATCH = 500

        fun enqueue(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<HealthWorker>()
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(1))
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
