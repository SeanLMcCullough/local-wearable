package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.sync.RingLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import localwearable.protocol.Command
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val START: Instant = Instant.parse("2026-01-01T13:00:00Z")

/** Behaves like the real ring, as far as we know it. Assumes blood oxygen stops heart rate. */
private class FakeRing(
    private val scope: CoroutineScope,
    private val oxygen: Int? = 97,
    dropsAfter: Duration? = null,
) : RingLink {
    override val frames = Channel<ByteArray>(Channel.UNLIMITED)
    val sent = mutableListOf<String>()
    private var isClosed = false
    private var heartRate: Job? = null
    private var measurement: Job? = null
    private val drop =
        dropsAfter?.let {
            scope.launch {
                delay(it)
                end("dropped")
            }
        }

    init {
        reply(0x0B, 80)
    }

    private fun reply(vararg bytes: Int) {
        frames.trySend(ByteArray(20) { bytes.getOrElse(it) { 0 }.toByte() })
    }

    override suspend fun send(command: Command) {
        if (isClosed) throw IOException("gone")
        val data = command.toByteArray()
        sent += data.take(2).joinToString("") { "%02x".format(it) }
        when (data[0].toInt()) {
            0x14 -> {
                heartRate?.cancel()
                heartRate =
                    scope.launch {
                        while (isActive) {
                            delay(1.seconds)
                            reply(0x14, 0, 0, 0, 0, 61)
                        }
                    }
            }

            0x15 -> {
                heartRate?.cancel()
            }

            0x23 -> {
                measurement?.cancel()
                if (data[1].toInt() == 2) measurement = scope.launch { measure() }
            }
        }
    }

    private suspend fun measure() {
        heartRate?.cancel()
        repeat(19) {
            delay(1.seconds)
            reply(0x24)
        }
        oxygen?.let { reply(0x24, 61, 0, 0, it) }
        reply(0x28)
    }

    private fun end(why: String) {
        isClosed = true
        heartRate?.cancel()
        measurement?.cancel()
        frames.close(IOException(why))
    }

    override fun close() {
        drop?.cancel()
        end("closed")
    }
}

private class Kept : RecorderOutput {
    val heartRate = mutableListOf<Sample>()
    val oxygen = mutableListOf<Sample>()
    var missed = 0
    var lost = 0

    override suspend fun heartRate(
        at: Instant,
        bpm: Int,
    ) {
        heartRate += Sample(at.epochSecond, bpm)
    }

    override suspend fun oxygen(
        at: Instant,
        percent: Int,
    ) {
        oxygen += Sample(at.epochSecond, percent)
    }

    override suspend fun battery(percent: Int) = assertEquals(80, percent)

    override suspend fun missedOxygen() {
        missed++
    }

    override suspend fun connected() = Unit

    override suspend fun lost() {
        lost++
    }
}

@OptIn(ExperimentalCoroutinesApi::class) // testTimeSource
class RecorderTest {
    private fun TestScope.recorder(
        kept: Kept,
        length: Duration,
        oxygenEvery: Duration?,
        connect: suspend () -> RingLink,
    ) = Recorder(connect, START.plusSeconds(length.inWholeSeconds), oxygenEvery, kept, { START.plusMillis(currentTime) }, testTimeSource)

    @Test
    fun `a night has steady heart rate and blood oxygen, and leaves the ring stopped`() =
        runTest(timeout = 60.seconds) {
            val kept = Kept()
            val ring = FakeRing(this)
            recorder(kept, 9.hours, 2.minutes) { ring }.run()
            assertTrue(kept.oxygen.size in 265..271, "${kept.oxygen.size} blood oxygen readings")
            // About 20 of every 120 seconds go to blood oxygen.
            assertTrue(kept.heartRate.size > 9 * 3600 * 0.8, "${kept.heartRate.size} heart rates")
            assertEquals(0, kept.missed)
            assertEquals(0, kept.lost)
            assertEquals(listOf("2300", "1500"), ring.sent.takeLast(2))
            assertTrue(currentTime.toInt() / 1000 in 9 * 3600..9 * 3600 + 2)
        }

    @Test
    fun `reconnects until the end, and says how often it had to`() =
        runTest {
            val kept = Kept()
            var tries = 0
            recorder(kept, 10.minutes, null) {
                tries++
                // Three minutes of luck, then out of range for a while.
                if (tries in 2..4) throw IOException("out of range")
                FakeRing(this, dropsAfter = 3.minutes.takeIf { tries == 1 })
            }.run()
            assertEquals(5, tries)
            assertEquals(4, kept.lost)
            val longest = kept.heartRate.zipWithNext { a, b -> b.at - a.at }.max()
            assertTrue(longest in 30..90, "longest gap $longest s")
            assertTrue(kept.heartRate.last().at >= START.epochSecond + 598)
        }

    @Test
    fun `counts blood oxygen the ring gave up on, and carries on`() =
        runTest {
            val kept = Kept()
            recorder(kept, 10.minutes, 1.minutes) { FakeRing(this, oxygen = null) }.run()
            assertTrue(kept.missed in 9..10, "${kept.missed}")
            assertTrue(kept.heartRate.size > 350, "${kept.heartRate.size}")
        }

    @Test
    fun `exercise never interrupts heart rate`() =
        runTest {
            val kept = Kept()
            val ring = FakeRing(this)
            recorder(kept, 5.minutes, null) { ring }.run()
            assertTrue(kept.heartRate.size >= 298)
            assertTrue(ring.sent.none { it == "2302" })
        }

    @Test
    fun `gives up on a ring that goes quiet, and tries again`() =
        runTest {
            val kept = Kept()
            var tries = 0
            val silent =
                object : RingLink {
                    override val frames = Channel<ByteArray>()

                    override suspend fun send(command: Command) = Unit

                    override fun close() = Unit
                }
            recorder(kept, 5.minutes, null) { if (tries++ == 0) silent else FakeRing(this) }.run()
            assertEquals(2, tries)
            assertTrue(kept.heartRate.first().at - START.epochSecond in 60..75)
        }

    @Test
    fun `minutes are saved as they go, and continued after a restart`() =
        runTest {
            val saved = mutableMapOf<Pair<Metric, Long>, ByteArray>()

            fun writer() =
                MinuteWriter(
                    recording = 1,
                    load = { metric, minute -> saved[metric to minute]?.let { RecordingMinute(1, metric, minute, it.copyOf()) } },
                    save = { rows -> rows.forEach { saved[it.metric to it.minute] = it.values.copyOf() } },
                )
            writer().apply {
                for (second in 0L..25) add(Metric.HEART_RATE, START.plusSeconds(second), 60)
                flush()
            }
            writer().apply {
                for (second in 40L..70) add(Metric.HEART_RATE, START.plusSeconds(second), 250)
                flush()
            }
            val rows = saved.map { (key, values) -> RecordingMinute(1, key.first, key.second, values) }
            val samples = rows.samples(Metric.HEART_RATE)
            assertEquals(26 + 31, samples.size)
            assertEquals(250, samples.last().value)
            assertContentEquals(ByteArray(14), saved.getValue(Metric.HEART_RATE to START.epochSecond / 60).copyOfRange(26, 40))
        }

    @Test
    fun `everyday charts get the middle of each stretch`() {
        val samples = List(600) { Sample(START.epochSecond + it, if (it % 10 == 0) 120 else 60) }
        assertEquals(listOf(Sample(START.epochSecond, 60), Sample(START.epochSecond + 300, 60)), summarised(samples, 300))
    }
}
