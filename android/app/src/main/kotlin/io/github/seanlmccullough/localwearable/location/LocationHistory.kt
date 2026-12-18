package io.github.seanlmccullough.localwearable.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import androidx.core.content.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds

/** @param keepDays null to keep points until they are deleted by hand */
data class LocationSettings(
    val isOn: Boolean = false,
    val keepDays: Int? = DEFAULT_KEEP_DAYS,
) {
    companion object {
        const val DEFAULT_KEEP_DAYS = 90
    }
}

/**
 * An optional record of where the phone was, one point with each sync. Off until the person
 * turns it on. Points stay on this phone and only leave it in an export they ask for.
 */
class LocationHistory(
    private val context: Context,
    private val log: (String) -> Unit,
) {
    private val preferences = context.getSharedPreferences("location", Context.MODE_PRIVATE)
    private val _settings =
        MutableStateFlow(
            LocationSettings(
                isOn = preferences.getBoolean(IS_ON, false),
                keepDays = preferences.getInt(KEEP_DAYS, LocationSettings.DEFAULT_KEEP_DAYS).takeIf { it > 0 },
            ),
        )
    val settings: StateFlow<LocationSettings> = _settings.asStateFlow()

    val dao by lazy { LocationDatabase.open(context).dao() }

    val count: Flow<Int> get() = dao.observeCount()

    /** Background access needs "Allow all the time", which Android asks for separately. */
    fun hasPermission(): Boolean =
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION).all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    suspend fun change(settings: LocationSettings) {
        preferences.edit {
            putBoolean(IS_ON, settings.isOn)
            putInt(KEEP_DAYS, settings.keepDays ?: 0)
        }
        _settings.update { settings }
        deleteExpired(Instant.now())
    }

    suspend fun deleteEverything() = dao.deleteBefore(Long.MAX_VALUE)

    /** Saves a point if history is on and the last one isn't recent. Never throws for lack of a fix. */
    suspend fun record() {
        if (!settings.value.isOn) return
        val now = Instant.now()
        deleteExpired(now)
        if (!isDue(dao.latestAt(), now.epochSecond)) return
        if (!hasPermission()) {
            log("Location: permission is missing")
            return
        }
        val location = withTimeoutOrNull(FIX_TIMEOUT) { currentLocation() }
        if (location == null) {
            log("Location: no fix")
            return
        }
        // History may have been turned off while waiting.
        if (!settings.value.isOn) return
        dao.add(
            LocationPoint(
                at = location.time / 1000,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMetres = location.accuracy,
                altitudeMetres = if (location.hasAltitude()) location.altitude else null,
            ),
        )
        log("Location: saved a point, accurate to ${location.accuracy.toInt()} m")
    }

    private suspend fun deleteExpired(now: Instant) {
        settings.value.keepDays?.let { dao.deleteBefore((now - Duration.ofDays(it.toLong())).epochSecond) }
    }

    @SuppressLint("MissingPermission") // Checked just before.
    private suspend fun currentLocation(): Location? =
        suspendCancellableCoroutine { continuation ->
            val manager = context.getSystemService(LocationManager::class.java)
            val provider =
                listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                    .firstOrNull { manager.isProviderEnabled(it) }
            if (provider == null) {
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            val request = LocationRequest.Builder(0).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
            manager.getCurrentLocation(provider, request, cancellation, context.mainExecutor) { location ->
                if (continuation.isActive) continuation.resume(location)
            }
        }

    companion object {
        private const val IS_ON = "isOn"
        private const val KEEP_DAYS = "keepDays"
        private val FIX_TIMEOUT = 30.seconds
        private const val SPACING_SECONDS = 10 * 60L

        /** Stops repeated manual syncs from filling the history. */
        internal fun isDue(
            latest: Long?,
            now: Long,
        ) = latest == null || now - latest >= SPACING_SECONDS || latest > now
    }
}
