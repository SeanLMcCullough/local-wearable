package io.github.seanlmccullough.localwearable.sync

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.seanlmccullough.localwearable.data.BatteryLevel
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.data.ownReadings
import io.github.seanlmccullough.localwearable.insights.checkUnusual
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
            app.dao.deleteImpossibleHeartRates()
            app.dao.deleteImpossibleComparedHeartRates()
            super.doWork().also { syncExtra() }
        }

    private var batteryCheck: BatteryCheck? = null

    /** The ring worn for comparison. It failing says nothing about the main one. */
    private suspend fun syncExtra() {
        val extra = app.dao.extraRing() ?: return
        // Read as often as the main ring, so that the two can be compared.
        val ring = extra.copy(heartRateEvery = app.dao.ring()?.heartRateEvery ?: extra.heartRateEvery)
        val error =
            withLink(ring) { link ->
                val result = session(ring, link, app.dao.latestComparedAt(ring.id, Metric.HEART_RATE)).run()
                app.dao.saveExtra(result.ring, result.readings.ownReadings(ring.since, pauses = emptyList()))
                result.error ?: if (result.isPastLimit) PAST_LIMIT else null
            }
        app.dao.setOutcome(ring.id, Instant.now().epochSecond, error)
        app.log.add("Second ring: ${error ?: "ok"}")
    }

    private fun session(
        ring: Ring,
        link: RingLink,
        lastHeartRate: Long?,
    ) = RingSession(link, ring, lastHeartRate?.let(Instant::ofEpochSecond), Instant.now(), ZoneId.systemDefault(), app.log::add)

    override suspend fun work(
        ring: Ring,
        link: RingLink,
    ): String? {
        val result = session(ring, link, app.dao.latestAt(ring.id, Metric.HEART_RATE)).run()
        app.dao.save(result.ring, result.readings.ownReadings(ring.since, app.dao.pauses(ring.id)))
        if (result.error == null) {
            val now = Instant.now().epochSecond
            result.ring.batteryPercent?.let { battery ->
                // Before a battery alert, a short live reading says whether the ring is on a finger.
                if (app.alerts.isBatteryAlertDue(battery)) {
                    val before = app.dao.lastBattery(ring.id)?.percent
                    val worn = runCatching { isWorn(link) }.getOrNull()
                    batteryCheck = BatteryCheck(worn, isCharging = before != null && battery > before)
                    app.log.add(
                        "Battery alert due: ${if (worn == null) {
                            "couldn't tell if worn"
                        } else if (worn) {
                            "worn"
                        } else {
                            "not worn"
                        }}",
                    )
                }
                app.dao.add(BatteryLevel(ring.id, now, battery))
            }
            app.recordings.mergeFinished(now, result.ring.batteryPercent)
        }
        return result.error
    }

    override suspend fun onFinished(
        ring: Ring,
        error: String?,
    ) {
        app.dao.setOutcome(ring.id, Instant.now().epochSecond, error)
        app.alerts.check(batteryCheck)
        checkUnusual(app, app.dao, app.insightsSetting)
    }

    companion object {
        const val PERIODIC = "sync"
        const val NOW = "sync-now"
        private const val PAST_LIMIT =
            "The second ring has logged more heart rate today than it can send. New readings appear after midnight."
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
