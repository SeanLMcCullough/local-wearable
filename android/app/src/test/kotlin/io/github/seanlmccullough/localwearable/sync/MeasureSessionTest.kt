package io.github.seanlmccullough.localwearable.sync

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import localwearable.protocol.Command
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private val RING = Ring("02:00:00:00:00:01", "Ring", id = 7)
private val AT: Instant = Instant.parse("2026-01-02T03:30:00Z")

/** Sends a warming-up frame every second, then [result] after [seconds]. */
private class MeasuringRing(
    private val scope: CoroutineScope,
    private val seconds: Int,
    private val result: String?,
) : RingLink {
    override val frames = Channel<ByteArray>(Channel.UNLIMITED)
    val opcodes = mutableListOf<Int>()

    init {
        reply("0b4b")
    }

    fun reply(hex: String) {
        val bytes = hex.padEnd(40, '0').chunked(2).map { it.toInt(16).toByte() }
        frames.trySend(bytes.toByteArray())
    }

    override suspend fun send(command: Command) {
        val data = command.toByteArray()
        opcodes += data[0].toInt()
        if (data[0].toInt() != 0x23 || data[1].toInt() == 0) return
        scope.launch {
            repeat(seconds) {
                delay(1.seconds)
                reply("24")
            }
            if (result == null) frames.close(IOException("dropped")) else reply(result)
        }
    }

    override fun close() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class) // testTimeSource
class MeasureSessionTest {
    @Test
    fun `saves blood oxygen and heart rate, keeping the link alive meanwhile`() =
        runTest {
            val link = MeasuringRing(this, seconds = 19, result = "244f6a416305")
            assertEquals(
                listOf(Reading(7, Metric.BLOOD_OXYGEN, AT.epochSecond, 99), Reading(7, Metric.HEART_RATE, AT.epochSecond, 79)),
                MeasureSession(link, RING, { AT }, testTimeSource).run(),
            )
            assertEquals(listOf(0x23, 0x3A, 0x3A, 0x23), link.opcodes)
        }

    @Test
    fun `gives up and stops the ring when there is no reading`() =
        runTest {
            val link = MeasuringRing(this, seconds = 300, result = "24")
            assertTrue(MeasureSession(link, RING, { AT }, testTimeSource).run().isEmpty())
            assertEquals(0x23, link.opcodes.last())
        }

    @Test
    fun `reports a dropped link`() =
        runTest {
            val link = MeasuringRing(this, seconds = 2, result = null)
            assertFailsWith<IOException> { MeasureSession(link, RING, { AT }, testTimeSource).run() }
        }
}
