package io.github.seanlmccullough.localwearable.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.health.HealthConnect
import io.github.seanlmccullough.localwearable.health.HealthWorker
import io.github.seanlmccullough.localwearable.homeassistant.UploadWorker
import io.github.seanlmccullough.localwearable.widget.ReadingsWidget
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** A task that needs a connection to the paired ring. */
abstract class RingWorker(
    context: Context,
    parameters: WorkerParameters,
    private val title: String,
) : CoroutineWorker(context, parameters) {
    protected val app = context.applicationContext as WearableApp

    /** Returns what went wrong, or null. */
    protected abstract suspend fun work(
        ring: Ring,
        link: RingLink,
    ): String?

    protected open suspend fun onFinished(
        ring: Ring,
        error: String?,
    ) = Unit

    override suspend fun doWork(): Result {
        // A recording keeps the ring to itself. Whatever the ring logs meanwhile is collected afterwards.
        if (app.recordings.resume()) return Result.success()
        // Someone else is wearing it.
        if (app.dao.ring()?.let { app.dao.isPaused(it.id) } == true) return Result.success()
        val error =
            app.dao.ring()?.let { ring ->
                app.log.add("$title started, ${if (MANUAL in tags) "manual" else "background"}")
                withLink(ring) { work(ring, it) }
            }
        app.dao.ring()?.let { onFinished(it, error) }
        app.log.add("$title finished: ${error ?: "ok"}")
        ReadingsWidget.refresh(app)
        // Even a failed sync can save some readings.
        if (app.login.load() != null) UploadWorker.enqueue(app)
        if (app.health.availability == HealthConnect.Availability.READY) HealthWorker.enqueue(app)
        return if (error == null) Result.success() else Result.failure(workDataOf(ERROR to error))
    }

    /** Connects to [ring] for as long as [block] takes. Returns what went wrong, or null. */
    protected suspend fun withLink(
        ring: Ring,
        block: suspend (RingLink) -> String?,
    ): String? {
        app.log.mask(ring.address)
        return try {
            // A ring accepts one connection, so tasks take turns.
            oneAtATime.withLock { app.connector.connect(ring.address).use { block(it) } }
        } catch (e: IOException) {
            e.message ?: "The ring disconnected"
        } catch (_: SecurityException) {
            "Allow nearby devices for this app in Android settings"
        }
    }

    companion object {
        const val ERROR = "error"
        private const val MANUAL = "manual"
        private val oneAtATime = Mutex()

        /** Starts a task the user asked for. Does nothing if it is already running. */
        fun startNow(
            context: Context,
            name: String,
            worker: Class<out ListenableWorker>,
        ) {
            val request =
                OneTimeWorkRequest
                    .Builder(worker)
                    .addTag(MANUAL)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request)
        }
    }
}
