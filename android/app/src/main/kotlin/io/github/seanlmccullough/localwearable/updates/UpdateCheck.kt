package io.github.seanlmccullough.localwearable.updates

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.alerts.notify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration

data class UpdateState(
    val installed: String,
    /** Whether to check every day. */
    val isOn: Boolean,
    /** A version newer than [installed], or null if none is known. */
    val newer: String?,
)

/**
 * Looks for new versions, because nothing else tells people who install outside an app store.
 * Off until turned on. Only asks for a web page, so GitHub learns nothing but the phone's IP address.
 */
class UpdateCheck(
    private val context: Context,
) {
    private val preferences = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val installed =
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            .orEmpty()
            .substringBefore('-')
    private val _state = MutableStateFlow(UpdateState(installed, preferences.getBoolean(IS_ON, false), known()))
    val state = _state.asStateFlow()

    private fun known() = preferences.getString(NEWEST, null)?.takeIf { isNewer(it, installed) }

    fun turn(on: Boolean) {
        preferences.edit { putBoolean(IS_ON, on) }
        _state.update { it.copy(isOn = on) }
        val work = WorkManager.getInstance(context)
        if (on) {
            val request =
                PeriodicWorkRequestBuilder<UpdateWorker>(Duration.ofDays(1))
                    .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                    .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            work.cancelUniqueWork(WORK)
        }
    }

    /** Throws an [IOException] if GitHub can't be reached or answers with something unexpected. */
    suspend fun check() {
        val newest = withContext(Dispatchers.IO) { newestVersion() }
        preferences.edit { putString(NEWEST, newest) }
        _state.update { it.copy(newer = known()) }
    }

    /** Mentions each version once. */
    fun notifyIfNew() {
        val newer = state.value.newer ?: return
        if (preferences.getString(NOTIFIED, null) == newer) return
        val title = context.getString(R.string.update_available, newer)
        val wasShown =
            context.notify(
                CHANNEL,
                context.getString(R.string.updates),
                NOTIFICATION,
                title,
                context.getString(R.string.update_tap),
                download(),
            )
        if (wasShown) preferences.edit { putString(NOTIFIED, newer) }
    }

    fun download() = Intent(Intent.ACTION_VIEW, LATEST.toUri())

    private fun newestVersion(): String {
        val connection = URL(LATEST).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "HEAD"
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            // The address it redirects to names the version, so there is no page to load.
            connection.instanceFollowRedirects = false
            // Android's default names the phone's model.
            connection.setRequestProperty("User-Agent", "local-wearable")
            return versionIn(connection.getHeaderField("Location")) ?: throw IOException("Unexpected answer (${connection.responseCode})")
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val LATEST = "https://github.com/SeanLMcCullough/local-wearable/releases/latest"
        const val TIMEOUT_MILLIS = 30_000
        const val IS_ON = "isOn"
        const val NEWEST = "newest"
        const val NOTIFIED = "notified"
        const val WORK = "update-check"
        const val CHANNEL = "UPDATES"
        const val NOTIFICATION = 100
    }
}

class UpdateWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as WearableApp
        return try {
            app.updates.check()
            app.updates.notifyIfNew()
            Result.success()
        } catch (e: IOException) {
            app.log.add("Update check failed: ${e.message ?: e.javaClass.simpleName}")
            Result.success() // Tomorrow is soon enough.
        }
    }
}

private val RELEASE = Regex("https://github\\.com/SeanLMcCullough/local-wearable/releases/tag/v(\\d{1,4}\\.\\d{1,4}\\.\\d{1,4})")

/** The version a release's address is for, or null for any other address. */
internal fun versionIn(address: String?): String? = address?.let { RELEASE.matchEntire(it) }?.groupValues?.get(1)

internal fun isNewer(
    version: String,
    than: String,
): Boolean {
    fun parts(text: String) = text.split('.').map { it.toIntOrNull() ?: 0 }
    val difference = parts(version).zip(parts(than)) { a, b -> a.compareTo(b) }
    return (difference.firstOrNull { it != 0 } ?: 0) > 0
}
