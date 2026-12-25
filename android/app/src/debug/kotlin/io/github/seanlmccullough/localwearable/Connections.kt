package io.github.seanlmccullough.localwearable

import android.content.Context
import io.github.seanlmccullough.localwearable.ble.NearbyRing
import io.github.seanlmccullough.localwearable.ble.NearbyRings
import io.github.seanlmccullough.localwearable.ble.RingConnector
import io.github.seanlmccullough.localwearable.ble.scanForRings
import io.github.seanlmccullough.localwearable.sync.RingConnections
import io.github.seanlmccullough.localwearable.sync.RingLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import localwearable.protocol.Command
import java.io.File
import java.io.IOException
import java.util.TimeZone
import kotlin.random.Random

/** Never a real ring: these addresses are only used in made-up data. */
private val SIMULATED = setOf("02:00:00:00:00:01", "02:00:00:00:00:02")

/** Has history from before it was added, as a borrowed ring does. */
private const val SIMULATED_BORROWED = "02:00:00:00:00:02"

/** Tests create a file to see a crowded room without any Bluetooth. Signals jump around as real ones do. */
internal fun nearbyRings(context: Context): Flow<List<NearbyRing>> =
    if (!File(context.filesDir, "simulated-scan").exists()) {
        scanForRings(context)
    } else {
        flow {
            val rings = NearbyRings()
            var tick = 0
            while (true) {
                for (i in 0 until minOf(2 + tick / 2, 14)) {
                    val isRing = i == 1 || i == 5
                    val name = if (isRing) "Anko43721191" else "Device ${i + 1}"
                    rings.add("02:00:00:00:00:0%X".format(i), name, isRing, -75 + Random.nextInt(-12, 12), tick * 500L)
                }
                // The one in use, held right against the phone.
                rings.add("02:00:00:00:00:01", "Anko43721191", true, -40, tick * 500L)
                emit(rings.inOrder(tick * 500L))
                tick++
                delay(500)
            }
        }
    }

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
            else -> SimulatedRing(away::exists, hasHistory = address == SIMULATED_BORROWED, context.filesDir)
        }
    }
}

private class SimulatedRing(
    private val isAway: () -> Boolean,
    private val hasHistory: Boolean,
    private val files: File,
) : RingLink {
    override val frames = Channel<ByteArray>(Channel.UNLIMITED)
    private val scope = CoroutineScope(Dispatchers.Default)
    private var heartRate: Job? = null
    private var measurement: Job? = null

    init {
        reply(0x0C, 0x72, 0, 2, 0, 0, 0, 0, 1, 1, 0, 0x56, 0)
        reply(0x03, *clock())
        // Tests can set the battery in simulated-battery, and take it off a finger with simulated-off-finger.
        reply(
            0x0B,
            File(files, "simulated-battery")
                .takeIf { it.exists() }
                ?.readText()
                ?.trim()
                ?.toIntOrNull() ?: 80,
        )
    }

    private fun clock(millis: Long = System.currentTimeMillis()): IntArray {
        val seconds = (millis + TimeZone.getDefault().getOffset(millis)) / 1000
        return IntArray(4) { (seconds shr (8 * it)).toInt() and 0xFF }
    }

    /** The last three hours: a heart rate and some steps every 6 minutes, and sleep throughout. */
    private fun sendHistory(isHeartRate: Boolean) {
        val now = System.currentTimeMillis()
        val times = (30 downTo 0).map { (now / 120_000 - it * 3) * 120_000 }
        if (isHeartRate) {
            reply(0x16, 0xF0, *clock(now), times.size, 0)
            times.forEachIndexed { i, at ->
                reply(0x16, 0xAA, i + 1, *clock(at), 1)
                reply(0x16, 0xA0, *clock(at), 0, 0, *IntArray(12) { 70 })
            }
        } else {
            for (at in times) {
                reply(0x10, *clock(at), 20)
                reply(0x11, *clock(at), *IntArray(6) { 0x28 })
            }
        }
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
            0x10 -> if (hasHistory && data[1].toInt() == 0) sendHistory(isHeartRate = false)
            0x16 -> if (hasHistory && data[1].toInt() == 0) sendHistory(isHeartRate = true) else reply(0x16, 0xFF)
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
            reply(0x14, *clock(), if (File(files, "simulated-off-finger").exists()) 0 else 62 + Random.nextInt(6))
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
