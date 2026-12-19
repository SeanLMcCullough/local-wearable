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
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.overview.SETTLES_AFTER
import io.github.seanlmccullough.localwearable.overview.nightIn
import io.github.seanlmccullough.localwearable.overview.nightOf
import io.github.seanlmccullough.localwearable.overview.nightWindow
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Copies what Health Connect doesn't have yet. Does nothing unless the person allows it. */
class HealthWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val app = context.applicationContext as WearableApp

    override suspend fun doWork(): Result =
        try {
            val count = share()
            if (count > 0) app.log.add("Health Connect: shared $count records")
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
        val shared = app.health.shared()
        val metrics = shared.mapNotNull { it.metric }.toSet()
        var count = 0
        while (metrics.isNotEmpty()) {
            val batch = app.dao.waitingForHealth(metrics, BATCH)
            if (batch.isEmpty()) break
            app.health.write(batch)
            app.dao.markInHealth(batch)
            count += batch.size
        }
        if (HealthKind.SLEEP in shared) count += shareNights()
        if (HealthKind.EXERCISE in shared) count += shareExercise()
        return count
    }

    /** Sleep goes a whole night at a time, and again if the ring adds to a night later. */
    private suspend fun shareNights(): Int {
        val zone = ZoneId.systemDefault()
        val waiting = app.dao.waitingForHealth(setOf(Metric.SLEEP_STAGE), Int.MAX_VALUE)
        var count = 0
        for (day in waiting.map { nightOf(it.at, zone) }.distinct()) {
            val window = nightWindow(day, zone)
            val readings = app.dao.readings(Metric.SLEEP_STAGE, window.first, window.last + 1)
            val night = nightIn(readings, window)
            // Still asleep, as far as we know.
            if (night != null && Instant.now().epochSecond - night.until < SETTLES_AFTER) continue
            if (night != null) {
                app.health.write(day, night)
                count++
            }
            app.dao.markInHealth(readings)
        }
        return count
    }

    private suspend fun shareExercise(): Int {
        val waiting = app.recordings.dao.exerciseWaitingForHealth()
        for (exercise in waiting) {
            app.health.write(exercise)
            app.recordings.dao.markInHealth(exercise.id)
        }
        return waiting.size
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
