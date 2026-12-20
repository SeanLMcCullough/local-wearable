package io.github.seanlmccullough.localwearable.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.ble.NearbyRing

/**
 * Returns a function that asks for permission, lists the rings in range, then has Android confirm
 * the chosen one. Pairing through Android lets the app reach the ring in the background.
 *
 * @param exclude the address of a ring that is already in use
 */
@Composable
fun rememberPairing(
    title: Int,
    exclude: String?,
    onPaired: (address: String, name: String) -> Unit,
    onProblem: (Int) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    var isPicking by rememberSaveable { mutableStateOf(false) }
    val confirmation =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val address = result.data?.chosenAddress()
            if (address == null) onProblem(R.string.pairing_failed) else onPaired(address, context.deviceName(address))
        }
    val permissions =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            when {
                !granted.values.all { it } -> onProblem(R.string.need_permission)
                !context.isBluetoothOn() -> onProblem(R.string.bluetooth_off)
                else -> isPicking = true
            }
        }
    if (isPicking) {
        RingPicker(
            title = title,
            exclude = exclude,
            onPick = { ring ->
                isPicking = false
                context.confirm(ring, { confirmation.launch(IntentSenderRequest.Builder(it).build()) }, onProblem)
            },
            onCancel = { isPicking = false },
            onFailed = {
                isPicking = false
                onProblem(R.string.pairing_failed)
            },
        )
    }
    return {
        permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
    }
}

private fun Context.isBluetoothOn() = getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

private fun Context.confirm(
    ring: NearbyRing,
    onFound: (IntentSender) -> Unit,
    onProblem: (Int) -> Unit,
) {
    val onlyThisRing = ScanFilter.Builder().setDeviceAddress(ring.address).build()
    val filter = BluetoothLeDeviceFilter.Builder().setScanFilter(onlyThisRing).build()
    val callback =
        object : CompanionDeviceManager.Callback() {
            @Deprecated("Newer versions still call this one by default")
            override fun onDeviceFound(intentSender: IntentSender) = onFound(intentSender)

            override fun onFailure(error: CharSequence?) = onProblem(R.string.pairing_failed)
        }
    getSystemService(CompanionDeviceManager::class.java)
        .associate(
            AssociationRequest
                .Builder()
                .addDeviceFilter(filter)
                .setSingleDevice(true)
                .build(),
            callback,
            null,
        )
}

@Suppress("DEPRECATION")
private fun Intent.chosenAddress(): String? {
    val address =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
                ?.deviceMacAddress
                ?.toString()
        } else {
            getParcelableExtra<ScanResult>(CompanionDeviceManager.EXTRA_DEVICE)?.device?.address
        }
    return address?.uppercase()
}

@SuppressLint("MissingPermission") // Granted before the picker opens.
private fun Context.deviceName(address: String): String =
    getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address).name ?: address
