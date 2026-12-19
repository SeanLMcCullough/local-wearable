package io.github.seanlmccullough.localwearable.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import io.github.seanlmccullough.localwearable.sync.RingConnections
import io.github.seanlmccullough.localwearable.sync.RingLink
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

@SuppressLint("MissingPermission") // Callers handle SecurityException.
class RingConnector(
    private val context: Context,
    private val log: (String) -> Unit,
) : RingConnections {
    /** Retries, because the ring often drops a connection while it is being set up. */
    override suspend fun connect(address: String): RingLink {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter?.isEnabled != true) throw IOException("Bluetooth is off")
        var lastError = IOException("The ring didn't answer")
        repeat(ATTEMPTS) { attempt ->
            log("Attempt ${attempt + 1} of $ATTEMPTS, ${if (attempt == 0) "direct" else "after a scan"}")
            // Direct is quickest, but Android may have forgotten how to address the ring.
            val device = if (attempt == 0) adapter.getRemoteDevice(address) else find(adapter, address)
            try {
                return withTimeoutOrNull(CONNECT_TIMEOUT) { GattLink.open(context, device, log) }
                    ?: throw IOException("The ring didn't answer")
            } catch (e: IOException) {
                log("Attempt ${attempt + 1} failed: ${e.message}")
                lastError = e
            }
        }
        throw lastError
    }

    /** Scanning is costly, so a ring that isn't found ends the sync instead of being retried. */
    private suspend fun find(
        adapter: BluetoothAdapter,
        address: String,
    ): BluetoothDevice =
        withTimeoutOrNull(SCAN_TIMEOUT) { scan(adapter, address).first() }
            ?: throw IOException("The ring is out of range")

    private fun scan(
        adapter: BluetoothAdapter,
        address: String,
    ): Flow<BluetoothDevice> =
        callbackFlow {
            val scanner = adapter.bluetoothLeScanner ?: throw IOException("Bluetooth is off")
            val callback =
                object : ScanCallback() {
                    override fun onScanResult(
                        callbackType: Int,
                        result: ScanResult,
                    ) {
                        if (trySend(result.device).isSuccess) log("Found the ring, signal ${result.rssi} dBm")
                    }

                    override fun onScanFailed(errorCode: Int) {
                        close(IOException("Bluetooth scan failed ($errorCode)"))
                    }
                }
            scanner.startScan(
                listOf(ScanFilter.Builder().setDeviceAddress(address).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                callback,
            )
            awaitClose { scanner.stopScan(callback) }
        }

    private companion object {
        const val ATTEMPTS = 4
        val CONNECT_TIMEOUT = 30.seconds
        val SCAN_TIMEOUT = 30.seconds
    }
}
