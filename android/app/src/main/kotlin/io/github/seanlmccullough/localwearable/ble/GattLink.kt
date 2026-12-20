package io.github.seanlmccullough.localwearable.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import io.github.seanlmccullough.localwearable.sync.RingLink
import kotlinx.coroutines.channels.Channel
import localwearable.protocol.Command
import localwearable.protocol.RingGatt
import java.io.IOException
import java.util.UUID

/**
 * A Bluetooth connection to a ring. Use from one coroutine at a time: Android allows a single
 * GATT operation in flight, and each one here waits for its callback.
 */
@SuppressLint("MissingPermission") // Callers handle SecurityException.
class GattLink private constructor(
    private val log: (String) -> Unit,
) : RingLink {
    override val frames = Channel<ByteArray>(Channel.UNLIMITED)
    private val completions = Channel<Unit>(Channel.UNLIMITED)
    private lateinit var gatt: BluetoothGatt
    private lateinit var writeCharacteristic: BluetoothGattCharacteristic

    @Suppress("DEPRECATION") // The replacement needs Android 17.
    private suspend fun open(
        context: Context,
        device: BluetoothDevice,
    ) {
        gatt = device.connectGatt(context, false, Callback(), BluetoothDevice.TRANSPORT_LE)
            ?: throw IOException("Bluetooth is unavailable")
        completions.receive()
        log("Connected, discovering services")
        started(gatt.discoverServices())
        val service = gatt.getService(UUID.fromString(RingGatt.SERVICE)) ?: throw IOException("Not a compatible ring")
        writeCharacteristic = service.characteristic(RingGatt.WRITE)
        val notify = service.characteristic(RingGatt.NOTIFY)
        if (!gatt.setCharacteristicNotification(notify, true)) throw IOException("Couldn't listen to the ring")
        val config = notify.getDescriptor(CLIENT_CONFIG) ?: throw IOException("Not a compatible ring")
        started(write(config, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE))
        log("Listening for data")
    }

    override suspend fun send(command: Command) = started(write(writeCharacteristic, command.toByteArray()))

    override fun close() {
        if (::gatt.isInitialized) {
            gatt.disconnect()
            gatt.close()
        }
        fail("Connection closed")
    }

    /** Waits for an operation's callback, which throws if the link has dropped. */
    private suspend fun started(accepted: Boolean) {
        if (!accepted) throw IOException("Bluetooth refused the request")
        completions.receive()
    }

    private fun fail(message: String) {
        val cause = IOException(message)
        completions.close(cause)
        frames.close(cause)
    }

    @Suppress("DEPRECATION")
    private fun write(
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ): Boolean {
        val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return gatt.writeCharacteristic(characteristic, value, type) == BluetoothStatusCodes.SUCCESS
        }
        characteristic.writeType = type
        characteristic.value = value
        return gatt.writeCharacteristic(characteristic)
    }

    @Suppress("DEPRECATION")
    private fun write(
        descriptor: BluetoothGattDescriptor,
        value: ByteArray,
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        }
        descriptor.value = value
        return gatt.writeDescriptor(descriptor)
    }

    private inner class Callback : BluetoothGattCallback() {
        private var connected = false

        private fun completed(status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) completions.trySend(Unit) else fail("Bluetooth error $status")
        }

        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int,
        ) {
            log("Connection state $newState, status $status")
            when {
                newState != BluetoothProfile.STATE_CONNECTED -> fail("The ring disconnected")

                // Android can report one connection twice, which must not complete the next operation.
                !connected -> completed(status).also { connected = true }
            }
        }

        override fun onServicesDiscovered(
            gatt: BluetoothGatt,
            status: Int,
        ) = completed(status)

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) = completed(status)

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) = completed(status)

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            frames.trySend(value.copyOf())
        }

        @Deprecated("Android 12 calls this one")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) frames.trySend(characteristic.value.copyOf())
        }
    }

    companion object {
        private val CLIENT_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private fun android.bluetooth.BluetoothGattService.characteristic(uuid: String) =
            getCharacteristic(UUID.fromString(uuid)) ?: throw IOException("Not a compatible ring")

        suspend fun open(
            context: Context,
            device: BluetoothDevice,
            log: (String) -> Unit,
        ): GattLink {
            val link = GattLink(log)
            try {
                link.open(context, device)
                return link
            } catch (e: Throwable) {
                link.close()
                throw e
            }
        }
    }
}
