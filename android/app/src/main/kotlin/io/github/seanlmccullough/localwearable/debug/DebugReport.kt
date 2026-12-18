package io.github.seanlmccullough.localwearable.debug

import android.Manifest
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.FileProvider
import io.github.seanlmccullough.localwearable.WearableApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Builds a text file with everything needed to diagnose a problem, and no readings. */
object DebugReport {
    private val FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss'Z'").withZone(ZoneOffset.UTC)

    suspend fun shareIntent(app: WearableApp): Intent {
        val file =
            withContext(Dispatchers.IO) {
                File(app.cacheDir, "shared").run {
                    mkdirs()
                    // Recent files stay, because another app may still be uploading one.
                    val yesterday = Instant.now() - Duration.ofDays(1)
                    listFiles()?.filter { it.lastModified() < yesterday.toEpochMilli() }?.forEach { it.delete() }
                    File(this, "local-wearable-log-${FILE_TIME.format(Instant.now())}.txt").apply { writeText(build(app)) }
                }
            }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, null)
    }

    private suspend fun build(app: WearableApp): String {
        val ring = app.dao.ring()
        val zone = ZoneId.systemDefault()
        return buildString {
            appendLine("Local Wearable debug log. Times are UTC. Readings are left out and the ring's address is masked.")
            appendLine("Exported: ${Instant.now()} (phone zone $zone, offset ${zone.rules.getOffset(Instant.now())})")
            appendLine("App: ${app.packageManager.getPackageInfo(app.packageName, 0).versionName}")
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Build: ${Build.DISPLAY}")
            appendLine("Bluetooth on: ${app.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled}")
            appendLine(
                "Permissions: connect=${app.has(
                    Manifest.permission.BLUETOOTH_CONNECT,
                )} scan=${app.has(Manifest.permission.BLUETOOTH_SCAN)}",
            )
            val unrestricted = app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)
            appendLine("Battery optimisation off: $unrestricted")
            appendLine("Standby bucket: ${app.getSystemService(UsageStatsManager::class.java).appStandbyBucket}")
            if (ring == null) {
                appendLine("Ring: none paired")
            } else {
                appendLine("Ring: firmware ${ring.firmware}, battery ${ring.batteryPercent}%, clock offset ${ring.clockOffsetSeconds} s")
                appendLine("Last complete sync: ${ring.lastSyncedAt?.let(Instant::ofEpochSecond)}")
            }
            val location = app.location.settings.value
            appendLine("Location history: ${if (location.isOn) "on" else "off"}, permission ${app.location.hasPermission()}")
            appendLine()
            appendLine("Stored readings:")
            app.dao.summary().forEach {
                appendLine("${it.metric}: ${it.count}, ${Instant.ofEpochSecond(it.earliest)} to ${Instant.ofEpochSecond(it.latest)}")
            }
            appendLine()
            appendLine("Recent app exits:")
            app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10).forEach {
                appendLine("${Instant.ofEpochMilli(it.timestamp)} reason ${it.reason} ${it.description.orEmpty()}")
            }
            appendLine()
            appendLine("Events:")
            append(app.log.read())
        }
    }

    private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
