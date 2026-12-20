package localwearable.protocol

import localwearable.protocol.HistorySync.Action
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HistorySyncTest {
    private val now = FIXTURE_TIME

    private fun steps(start: Instant = now) = Frame.StepBlock(start, List(15) { 0 })

    private fun heartRate(start: Instant = now) = Frame.HeartRateBlock(start, 0, List(12) { 70 })

    private fun segment(index: Int) = Frame.HeartRateSegment(index, now, blocks = 1)

    private fun assertSends(
        command: Command,
        action: Action,
    ) = assertEquals(command, assertIs<Action.Send>(action).command)

    @Test
    fun `reads steps then heart rate for each day`() {
        val sync = HistorySync(0..1, now)
        assertSends(Command.requestStepHistory(0), sync.start())
        assertEquals(Action.KeepReading, sync.onFrame(steps()))
        assertSends(Command.requestHeartRateHistory(0), sync.onQuiet())
        assertEquals(Action.KeepReading, sync.onFrame(Frame.HeartRateHeader(1)))
        assertEquals(Action.KeepReading, sync.onFrame(segment(1)))
        assertEquals(Action.AlmostDone(), sync.onFrame(heartRate()))
        assertSends(Command.requestStepHistory(1), sync.onQuiet())
        assertSends(Command.requestHeartRateHistory(1), sync.onQuiet())
        assertEquals(Action.AlmostDone(), sync.onFrame(Frame.HeartRateHeader(0)))
        assertEquals(Action.Finished, sync.onQuiet())
        assertEquals(emptySet(), sync.incompleteHeartRateDays)
        assertEquals(listOf(steps()), sync.steps)
        assertEquals(listOf(heartRate()), sync.heartRate)
    }

    @Test
    fun `reports heart rate that stops early`() {
        val sync = HistorySync(0..1, now)
        sync.start()
        sync.onQuiet()
        sync.onFrame(Frame.HeartRateHeader(2))
        sync.onFrame(segment(1))
        assertEquals(Action.KeepReading, sync.onFrame(heartRate()))
        sync.onQuiet() // the second segment never came
        sync.onQuiet()
        assertEquals(Action.Finished, sync.onQuiet()) // day 1 sent nothing at all
        assertEquals(setOf(0, 1), sync.incompleteHeartRateDays)
        assertEquals(listOf(heartRate()), sync.heartRate)
    }

    private fun HistorySync.receive(
        announced: Int,
        sent: Int,
    ) {
        onFrame(Frame.HeartRateHeader(announced))
        repeat(sent) {
            onFrame(segment(it + 1 and 0xFF))
            onFrame(heartRate(now.minusSeconds(300L * (it + 1))))
        }
    }

    @Test
    fun `a ring that can only send what is over 256 is not cut short`() {
        for ((announced, sent) in listOf(281 to 25, 256 to 0)) {
            val sync = HistorySync(0..0, now)
            sync.start()
            sync.onQuiet()
            sync.receive(announced, sent)
            assertEquals(Action.Finished, sync.onQuiet())
            assertEquals(emptySet(), sync.incompleteHeartRateDays)
            assertEquals(setOf(0), sync.limitedHeartRateDays)
            assertEquals(sent, sync.heartRate.size)
        }
    }

    @Test
    fun `any other number is still cut short`() {
        for ((announced, sent) in listOf(281 to 24, 281 to 26, 250 to 10)) {
            val sync = HistorySync(0..0, now)
            sync.start()
            sync.onQuiet()
            sync.receive(announced, sent)
            sync.onQuiet()
            assertEquals(setOf(0), sync.incompleteHeartRateDays, "$sent of $announced")
            assertEquals(emptySet(), sync.limitedHeartRateDays)
        }
    }

    @Test
    fun `keeps everything from a ring that can send more than 256`() {
        val sync = HistorySync(0..0, now)
        sync.start()
        sync.onQuiet()
        sync.receive(announced = 281, sent = 281)
        assertEquals(281, sync.heartRate.size)
        assertEquals(emptySet(), sync.incompleteHeartRateDays + sync.limitedHeartRateDays)
    }

    /** A recording makes the ring log every 2 minutes, which it sends as one long segment. */
    @Test
    fun `reads all of a segment too long for its count`() {
        val sync = HistorySync(0..0, now)
        sync.start()
        sync.onQuiet()
        sync.onFrame(Frame.HeartRateHeader(1))
        sync.onFrame(Frame.HeartRateSegment(1, now, blocks = 300 - 256))
        repeat(300) { sync.onFrame(heartRate(now.minusSeconds(120L * (300 - it)))) }
        assertEquals(Action.Finished, sync.onQuiet())
        assertEquals(300, sync.heartRate.size)
        assertEquals(emptySet(), sync.incompleteHeartRateDays)
    }

    @Test
    fun `an end frame alone means an empty day, but not after a header`() {
        val sync = HistorySync(0..1, now)
        sync.start()
        sync.onQuiet()
        assertSends(Command.requestStepHistory(1), sync.onFrame(Frame.HeartRateEnd))
        sync.onQuiet()
        sync.onFrame(Frame.HeartRateHeader(1))
        assertEquals(Action.Finished, sync.onFrame(Frame.HeartRateEnd))
        assertEquals(setOf(1), sync.incompleteHeartRateDays)
    }

    @Test
    fun `live readings do not hold the timer open`() {
        val sync = HistorySync(0..0, now)
        sync.start()
        assertEquals(Action.Ignore, sync.onFrame(Frame.LiveHeartRate(now, 70)))
        assertEquals(Action.Ignore, sync.onFrame(Frame.Battery(75)))
    }

    @Test
    fun `a refusal moves on, but only for the current request`() {
        val sync = HistorySync(0..0, now)
        sync.start()
        assertEquals(Action.Ignore, sync.onFrame(Frame.Refused(0x16)))
        assertSends(Command.requestHeartRateHistory(0), sync.onFrame(Frame.Refused(0x10)))
        assertEquals(Action.Finished, sync.onFrame(Frame.Refused(0x16)))
        assertEquals(emptySet(), sync.incompleteHeartRateDays)
    }

    @Test
    fun `keeps late blocks and drops repeats`() {
        val sync = HistorySync(0..0, now)
        sync.start()
        sync.onFrame(steps())
        sync.onQuiet()
        val late = steps(now.minusSeconds(900))
        assertEquals(Action.Ignore, sync.onFrame(late))
        sync.onFrame(late)
        assertEquals(listOf(steps(), late), sync.steps)
    }

    @Test
    fun `drops blocks from the future`() {
        val sync = HistorySync(0..0, now)
        sync.start()
        assertEquals(Action.KeepReading, sync.onFrame(steps(now.plusSeconds(1))))
        assertEquals(emptyList(), sync.steps)
    }
}
