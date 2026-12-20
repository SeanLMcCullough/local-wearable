package io.github.seanlmccullough.localwearable

import android.content.Context
import io.github.seanlmccullough.localwearable.ble.RingConnector
import io.github.seanlmccullough.localwearable.sync.RingConnections
import io.github.seanlmccullough.localwearable.sync.RingLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import localwearable.protocol.Command
import java.io.File
import java.io.IOException
import java.util.TimeZone
import kotlin.random.Random

/** Never a real ring: these addresses are only used in made-up data. */
private val SIMULATED = setOf("02:00:00:00:00:01", "02:00:00:00:00:02")

/** Only in debug builds: an emulator has no Bluetooth, so this stands in for a ring. */
internal fun ringConnections(
    context: Context,
    log: (String) -> Unit,
): RingConnections {
    val real = RingConnector(context, log)
    // Tests create this file to take the ring out of range.
    val away = File(context.filesDir, "simulated-ring-away")
    return RingConnections { address ->
        when {
            address !in SIMULATED -> real.connect(address)
            away.exists() -> throw IOException("The ring is out of range")
            else -> SimulatedRing(away::exists)
        }
    }
}

private class SimulatedRing(
    private val isAway: () -> Boolean,
) : RingLink {
    override val frames = Channel<ByteArray>(Channel.UNLIMITED)
    private val scope = CoroutineScope(Dispatchers.Default)
    private var heartRate: Job? = null
    private var measurement: Job? = null

    init {
        reply(0x0C, 0x72, 0, 2, 0, 0, 0, 0, 1, 1, 0, 0x56, 0)
        reply(0x03, *clock())
        reply(0x0B, 80)
    }

    private fun clock(): IntArray {
        val now = System.currentTimeMillis()
        val seconds = (now + TimeZone.getDefault().getOffset(now)) / 1000
        return IntArray(4) { (seconds shr (8 * it)).toInt() and 0xFF }
    }

    private fun reply(vararg bytes: Int) {
        frames.trySend(ByteArray(20) { bytes.getOrElse(it) { 0 }.toByte() })
    }

    override suspend fun send(command: Command) {
        if (isAway()) {
            close()
            throw IOException("The ring disconnected")
        }
        val data = command.toByteArray()
        when (data[0].toInt()) {
            0x01, 0x19 -> frames.trySend(data)
            0x16 -> reply(0x16, 0xFF)
            0x14 -> heartRate = heartRate.replacedBy { beat() }
            0x15 -> heartRate?.cancel()
            0x23 -> if (data[1].toInt() == 2) measurement = measurement.replacedBy { measure() } else measurement?.cancel()
        }
    }

    private fun Job?.replacedBy(work: suspend CoroutineScope.() -> Unit): Job {
        this?.cancel()
        return scope.launch(block = work)
    }

    private suspend fun CoroutineScope.beat() {
        while (isActive) {
            reply(0x14, *clock(), 62 + Random.nextInt(6))
            delay(1000)
        }
    }

    /** Like a real one: nothing for 20 seconds, then one value. Assumes heart rate stops meanwhile. */
    private suspend fun measure() {
        heartRate?.cancel()
        repeat(19) {
            reply(0x24)
            delay(1000)
        }
        reply(0x24, 64, 110, 70, 95 + Random.nextInt(4), 5)
        reply(0x28)
    }

    override fun close() {
        scope.cancel()
        frames.close(IOException("Connection closed"))
    }
}
