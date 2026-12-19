package io.github.seanlmccullough.localwearable.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.sync.SyncWorker
import io.github.seanlmccullough.localwearable.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

/** Keeps measuring with the screen off and the app closed. Android restarts it if it has to end it. */
class RecordingService : Service() {
    private val app get() = applicationContext as WearableApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == STOP) {
            scope.launch {
                work?.cancelAndJoin()
                val running = app.recordings.dao.running()
                if (running == null) leave() else finish(running)
            }
            return START_NOT_STICKY
        }
        try {
            // Android allows only seconds between starting a service and this.
            ServiceCompat.startForeground(this, NOTIFICATION, notification(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: SecurityException) {
            return refused(e) // Nearby devices permission was taken away.
        } catch (e: IllegalStateException) {
            return refused(e) // Android forbids it right now.
        }
        if (work?.isActive != true) work = scope.launch { record() }
        return START_STICKY
    }

    private fun refused(reason: Exception): Int {
        app.log.add("Recording couldn't start: ${reason.message}")
        stopSelf()
        return START_NOT_STICKY
    }

    private suspend fun record() {
        val recording = app.recordings.dao.running() ?: return leave()
        val ring = app.dao.ring()?.takeIf { it.id == recording.ring } ?: return finish(recording)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(recording))
        val seconds = (recording.plannedUntil - Instant.now().epochSecond).coerceAtLeast(1)
        val wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocalWearable:recording")
        wakeLock.acquire((seconds + 60) * 1000)
        app.recordings.begin(recording.id)
        app.log.mask(ring.address)
        app.log.add("Recording ${recording.kind} under way")
        val dao = app.recordings.dao
        val writer = MinuteWriter(recording.id, { metric, minute -> dao.minute(recording.id, metric, minute) }, dao::save)
        try {
            Recorder(
                connect = {
                    try {
                        app.connector.connect(ring.address)
                    } catch (_: SecurityException) {
                        throw IOException("Allow nearby devices for this app in Android settings")
                    }
                },
                until = Instant.ofEpochSecond(recording.plannedUntil),
                oxygenEvery = recording.oxygenEvery.takeIf { it > 0 }?.seconds,
                output = Output(recording.id, writer),
                log = app.log::add,
            ).run()
            writer.flush()
            finish(recording)
        } finally {
            withContext(NonCancellable) { writer.flush() }
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    private suspend fun finish(recording: Recording) {
        app.recordings.finish(recording.id)
        app.recordings.end()
        // Collects what the ring logged by itself, such as sleep.
        SyncWorker.syncNow(app)
        leave()
    }

    private fun leave() {
        app.recordings.end()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        app.recordings.end()
        scope.cancel()
    }

    private inner class Output(
        private val id: Long,
        private val writer: MinuteWriter,
    ) : RecorderOutput {
        private val dao = app.recordings.dao
        private var isConnected = false

        override suspend fun heartRate(
            at: Instant,
            bpm: Int,
        ) {
            writer.add(Metric.HEART_RATE, at, bpm)
            app.recordings.show { it.copy(heartRate = Sample(at.epochSecond, bpm)) }
        }

        override suspend fun oxygen(
            at: Instant,
            percent: Int,
        ) {
            writer.add(Metric.BLOOD_OXYGEN, at, percent)
            app.recordings.show { it.copy(oxygen = Sample(at.epochSecond, percent)) }
        }

        override suspend fun battery(percent: Int) = dao.setBattery(id, percent)

        override suspend fun missedOxygen() = dao.addMissedOxygen(id)

        override suspend fun connected() {
            isConnected = true
            app.recordings.show { it.copy(isConnected = true) }
        }

        override suspend fun lost() {
            writer.flush()
            // Failing to find it again is the same loss.
            if (isConnected) dao.addDrop(id)
            isConnected = false
            app.recordings.show { it.copy(isConnected = false) }
        }
    }

    /** Counts by itself, so it needs no updating. Shows no readings, because anyone can see it. */
    private fun notification(recording: Recording?): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopping = Intent(this, RecordingService::class.java).setAction(STOP)
        val stop = PendingIntent.getService(this, 1, stopping, PendingIntent.FLAG_IMMUTABLE)
        val isExercise = recording?.kind == RecordingKind.EXERCISE
        val builder =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_ring)
                .setContentTitle(getString(if (isExercise) R.string.recording_exercise else R.string.recording_sleep))
                .setContentText(getString(R.string.recording_keep_close))
                .setContentIntent(open)
                .setOngoing(true)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build())
        if (recording != null) {
            // Time so far for exercise, and time left for sleep.
            builder
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(!isExercise)
                .setWhen((if (isExercise) recording.startedAt else recording.plannedUntil) * 1000)
        }
        return builder.build()
    }

    companion object {
        const val STOP = "stop"
        private const val CHANNEL = "RECORDING"
        private const val NOTIFICATION = 200
    }
}
