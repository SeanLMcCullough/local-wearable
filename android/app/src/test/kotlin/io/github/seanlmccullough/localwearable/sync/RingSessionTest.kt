package io.github.seanlmccullough.localwearable.sync

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import localwearable.protocol.Command
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val ADDRESS = "02:00:00:00:00:01"
private const val RING_ID = 7L
private val NOW: Instant = Instant.parse("2026-01-02T03:30:00Z")
private val PLUS_10: ZoneOffset = ZoneOffset.ofHours(10)
private val PLUS_11: ZoneOffset = ZoneOffset.ofHours(11)

/** Answers like a real ring, with its clock set to [offset] plus [drift]. */
private class FakeRing(
    private val offset: ZoneOffset = PLUS_10,
    private val drift: Duration = Duration.ZERO,
    private val heartRateAt: List<Instant> = listOf(NOW - Duration.ofMinutes(5)),
    private val dropAfterReadings: Int? = null,
    private val takesSettings: Boolean = true,
) : RingLink {
    override val frames = Channel<ByteArray>(Channel.UNLIMITED)
    val sent = mutableListOf<Command>()
    val opcodes get() = sent.map { it.toByteArray()[0].toInt() }

    init {
        reply("0c7200020000000001" + "01005600")
        reply("03" + time(NOW + drift))
        reply("0b4b")
    }

    private fun reply(hex: String) {
        frames.trySend(
            hex
                .padEnd(40, '0')
                .chunked(2)
                .map { it.toInt(16).toByte() }
                .toByteArray(),
        )
    }

    private fun hex(
        value: Long,
        bytes: Int,
    ) = (0 until bytes).joinToString("") { "%02x".format(value shr (8 * it) and 0xFF) }

    private fun time(at: Instant) = hex(at.epochSecond + offset.totalSeconds, 4)

    override suspend fun send(command: Command) {
        sent += command
        val data = command.toByteArray()
        val today = data[1].toInt() == 0
        when (data[0].toInt()) {
            0x01, 0x19 -> if (takesSettings) reply(data.joinToString("") { "%02x".format(it) })
            0x10 -> if (today) reply("10" + time(NOW - Duration.ofMinutes(10)) + "0007") else reply("90")
            0x16 -> if (today) sendHeartRate() else reply("16ff")
        }
    }

    private fun sendHeartRate() {
        reply("16f000000000" + hex(heartRateAt.size.toLong(), 2))
        // Like a real ring, which counts what to send in one byte.
        heartRateAt.take(heartRateAt.size % 256).forEachIndexed { i, at ->
            if (i == dropAfterReadings) {
                frames.close(IOException("dropped"))
                return
            }
            reply("16aa" + hex(i + 1L, 1) + time(at) + "01")
            reply("16a0" + time(at) + "0000" + "46".repeat(12))
        }
    }

    override fun close() = Unit
}

class RingSessionTest {
    private val syncedRing =
        Ring(
            ADDRESS,
            "Ring",
            clockOffsetSeconds = PLUS_10.totalSeconds,
            lastSyncedAt = NOW.epochSecond - 900,
            id = RING_ID,
            heartRateSetTo = 6,
            heartRateSetAt = NOW.epochSecond - 86_400,
        )

    private suspend fun sync(
        link: RingLink,
        ring: Ring = syncedRing,
        zone: ZoneId = PLUS_10,
    ) = RingSession(link, ring, lastHeartRate = null, now = NOW, zone = zone, log = {}).run()

    private fun heartRate(at: Instant) = Reading(RING_ID, Metric.HEART_RATE, at.epochSecond, 70)

    private val steps = Reading(RING_ID, Metric.STEPS, NOW.epochSecond - 9 * 60, 7)

    @Test
    fun `first sync reads every day and sets the clock`() =
        runTest {
            val link = FakeRing()
            val result = sync(link, Ring(ADDRESS, "Ring", id = RING_ID))
            assertNull(result.error)
            assertEquals(List(7) { listOf(0x10, 0x16) }.flatten() + 0x01 + 0x19, link.opcodes)
            assertEquals(listOf(heartRate(NOW - Duration.ofMinutes(5)), steps), result.readings)
            assertEquals(
                Ring(ADDRESS, "Ring", "00010056V114", 75, PLUS_10.totalSeconds, NOW.epochSecond, id = RING_ID)
                    .copy(heartRateSetTo = 6, heartRateSetAt = NOW.epochSecond),
                result.ring,
            )
        }

    @Test
    fun `a borrowed ring is only read from the day it was added`() =
        runTest {
            val link = FakeRing()
            assertNull(sync(link, Ring(ADDRESS, "Ring", id = RING_ID, since = NOW.epochSecond - 60)).error)
            assertEquals(listOf(0x10, 0x16, 0x01, 0x19), link.opcodes)
        }

    @Test
    fun `later syncs read only today and change no settings`() =
        runTest {
            val link = FakeRing()
            assertNull(sync(link).error)
            assertEquals(listOf(0x10, 0x16), link.opcodes)
        }

    @Test
    fun `rereads every day since the last complete sync`() =
        runTest {
            val link = FakeRing()
            sync(link, syncedRing.copy(lastSyncedAt = (NOW - Duration.ofDays(2)).epochSecond))
            assertEquals(6, link.sent.size)
        }

    @Test
    fun `keeps what arrived when the link drops`() =
        runTest {
            val first = NOW - Duration.ofMinutes(10)
            val link = FakeRing(heartRateAt = listOf(first, NOW - Duration.ofMinutes(5)), dropAfterReadings = 1)
            val result = sync(link)
            assertNotNull(result.error)
            assertEquals(listOf(heartRate(first), steps), result.readings)
            assertEquals(syncedRing.lastSyncedAt, result.ring.lastSyncedAt)
        }

    @Test
    fun `a day with more readings than the ring can send still counts as synced`() =
        runTest {
            val readings = (281 downTo 1).map { NOW - Duration.ofMinutes(it * 5L) }
            val link = FakeRing(heartRateAt = readings)
            val result = sync(link, syncedRing.copy(heartRateEvery = 5, heartRateSetTo = 5))
            assertNull(result.error)
            assertEquals(NOW.epochSecond, result.ring.lastSyncedAt)
            assertEquals(true, result.isPastLimit)
            assertEquals(25, result.readings.count { it.metric == Metric.HEART_RATE })
            assertEquals(listOf(0x10, 0x16), link.opcodes)
        }

    @Test
    fun `after travel, reads history with the old offset before setting the clock`() =
        runTest {
            val link = FakeRing(offset = PLUS_10)
            val result = sync(link, zone = PLUS_11)
            assertEquals(listOf(0x10, 0x16, 0x01), link.opcodes)
            assertEquals(heartRate(NOW - Duration.ofMinutes(5)), result.readings.first())
            assertEquals(PLUS_11.totalSeconds, result.ring.clockOffsetSeconds)
        }

    @Test
    fun `fixes a badly wrong clock before reading history`() =
        runTest {
            val link = FakeRing(drift = Duration.ofDays(-400))
            assertNull(sync(link).error)
            assertEquals(listOf(0x01, 0x10, 0x16), link.opcodes)
        }

    @Test
    fun `turns logging back on when readings stop`() =
        runTest {
            val link = FakeRing(heartRateAt = listOf(NOW - Duration.ofHours(2)))
            assertNull(sync(link).error)
            assertEquals(Command.autoLogging(enabled = true, cadenceMinutes = 6), link.sent.last())
        }

    @Test
    fun `sends a changed heart rate setting once`() =
        runTest {
            val link = FakeRing()
            val result = sync(link, syncedRing.copy(heartRateEvery = 10))
            assertEquals(Command.autoLogging(enabled = true, cadenceMinutes = 10), link.sent.last())
            assertEquals(10, result.ring.heartRateSetTo)
            assertEquals(listOf(0x10, 0x16), FakeRing().also { sync(it, result.ring) }.opcodes)
        }

    @Test
    fun `sets it again when another app changed it`() =
        runTest {
            val everyThree = (20 downTo 1).map { NOW - Duration.ofMinutes(it * 3L) }
            assertEquals(0x19, FakeRing(heartRateAt = everyThree).also { sync(it) }.opcodes.last())
        }

    @Test
    fun `a ring that ignores the setting still syncs`() =
        runTest {
            val result = sync(FakeRing(takesSettings = false), syncedRing.copy(heartRateEvery = 10))
            assertNull(result.error)
            assertEquals(6, result.ring.heartRateSetTo)
        }

    @Test
    fun `works in a part-hour time zone`() =
        runTest {
            val link = FakeRing(offset = ZoneOffset.ofHours(9))
            val result = sync(link, Ring(ADDRESS, "Ring", id = RING_ID), ZoneId.of("Australia/Darwin"))
            assertNull(result.error)
            assertEquals(heartRate(NOW - Duration.ofMinutes(5)), result.readings.first())
            assertEquals(9 * 3600, result.ring.clockOffsetSeconds)
        }
}
