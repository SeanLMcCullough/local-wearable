package io.github.seanlmccullough.localwearable.sync

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.seanlmccullough.localwearable.data.BatteryLevel
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class SyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : RingWorker(context, parameters, "Sync") {
    /** Location doesn't depend on the ring, so it is saved even when the ring is out of reach. */
    override suspend fun doWork(): Result =
        coroutineScope {
            launch { app.location.record() }
            super.doWork()
        }

    override suspend fun work(
        ring: Ring,
        link: RingLink,
    ): String? {
        val lastHeartRate = app.dao.latestAt(ring.id, Metric.HEART_RATE)?.let(Instant::ofEpochSecond)
        val result = RingSession(link, ring, lastHeartRate, Instant.now(), ZoneId.systemDefault(), app.log::add).run()
        app.dao.save(result.ring, result.readings)
        if (result.error == null) {
            val now = Instant.now().epochSecond
            result.ring.batteryPercent?.let { app.dao.add(BatteryLevel(ring.id, now, it)) }
            app.recordings.mergeFinished(now, result.ring.batteryPercent)
        }
        return result.error
    }

    override suspend fun onFinished(
        ring: Ring,
        error: String?,
    ) {
        app.dao.setOutcome(ring.id, Instant.now().epochSecond, error)
        app.alerts.check()
    }

    companion object {
        const val PERIODIC = "sync"
        const val NOW = "sync-now"
        private val INTERVAL = Duration.ofMinutes(15) // the shortest Android allows

        /** Safe to call often. The first background sync waits one interval, because pairing also syncs. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(INTERVAL).setInitialDelay(INTERVAL).build()
            WorkManager
                .getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun syncNow(context: Context) = startNow(context, NOW, SyncWorker::class.java)
    }
}
