package io.github.seanlmccullough.localwearable.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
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
import androidx.compose.ui.platform.LocalContext
import io.github.seanlmccullough.localwearable.R
import java.util.regex.Pattern

/**
 * Returns a function that asks for permission, then shows Android's own device picker.
 * Pairing through it lets the app reach the ring in the background.
 */
@Composable
fun rememberPairing(
    onPaired: (address: String, name: String) -> Unit,
    onProblem: (Int) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val address = result.data?.chosenAddress()
            if (address == null) onProblem(R.string.pairing_failed) else onPaired(address, context.deviceName(address))
        }
    val permissions =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.all { it }) {
                context.findRing({ picker.launch(IntentSenderRequest.Builder(it).build()) }, onProblem)
            } else {
                onProblem(R.string.need_permission)
            }
        }
    return {
        permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
    }
}

private fun Context.findRing(
    onFound: (IntentSender) -> Unit,
    onProblem: (Int) -> Unit,
) {
    if (getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled != true) {
        onProblem(R.string.bluetooth_off)
        return
    }
    // The ring doesn't advertise its data service, so it can only be recognised by name.
    val filter = BluetoothLeDeviceFilter.Builder().setNamePattern(Pattern.compile("Anko.*")).build()
    val callback =
        object : CompanionDeviceManager.Callback() {
            @Deprecated("Newer versions still call this one by default")
            override fun onDeviceFound(intentSender: IntentSender) = onFound(intentSender)

            override fun onFailure(error: CharSequence?) = onProblem(R.string.pairing_failed)
        }
    getSystemService(CompanionDeviceManager::class.java)
        .associate(AssociationRequest.Builder().addDeviceFilter(filter).build(), callback, null)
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
