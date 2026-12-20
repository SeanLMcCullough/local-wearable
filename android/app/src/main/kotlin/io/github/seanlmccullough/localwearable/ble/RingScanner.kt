package io.github.seanlmccullough.localwearable.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.SystemClock
import io.github.seanlmccullough.localwearable.R
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

private const val RING_NAME_PREFIX = "Anko"

/** What rings of this family send as their maker, whatever name they are sold under. The letters JY. */
private const val RING_MAKER_ID = 0x594A

/**
 * Rings in range, closest first, for as long as it is collected. Needs the scan permission.
 *
 * @param anyName also lists other named devices, for compatible rings sold under another name
 */
@SuppressLint("MissingPermission")
fun nearbyRings(
    context: Context,
    anyName: Boolean,
): Flow<List<NearbyRing>> =
    callbackFlow {
        val scanner =
            context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
                ?: throw IOException("Bluetooth is off")
        val rings = NearbyRings()
        val callback =
            object : ScanCallback() {
                override fun onScanResult(
                    callbackType: Int,
                    result: ScanResult,
                ) {
                    val record = result.scanRecord ?: return
                    val isRing = record.getManufacturerSpecificData(RING_MAKER_ID) != null
                    val name =
                        record.deviceName?.takeIf { it.isNotBlank() }
                            ?: if (isRing) context.getString(R.string.unnamed_ring) else return
                    if (!(anyName || isRing || name.startsWith(RING_NAME_PREFIX))) return
                    val now = SystemClock.elapsedRealtime()
                    rings.add(result.device.address, name, result.rssi, now)
                    trySend(rings.closestFirst(now))
                }

                override fun onScanFailed(errorCode: Int) {
                    close(IOException("Bluetooth scan failed ($errorCode)"))
                }
            }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        // Drops rings that have gone quiet. Runs on the main thread, as scan results do.
        launch {
            while (isActive) {
                delay(2.seconds)
                trySend(rings.closestFirst(SystemClock.elapsedRealtime()))
            }
        }
        awaitClose { scanner.stopScan(callback) }
    }.conflate().distinctUntilChanged()
