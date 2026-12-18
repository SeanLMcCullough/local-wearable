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
        assertEquals(Action.KeepReading, sync.onFrame(heartRate()))
        assertSends(Command.requestStepHistory(1), sync.onFrame(Frame.HeartRateEnd))
        assertSends(Command.requestHeartRateHistory(1), sync.onQuiet())
        assertEquals(Action.Finished, sync.onQuiet())
        assertEquals(listOf(steps()), sync.steps)
        assertEquals(listOf(heartRate()), sync.heartRate)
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
