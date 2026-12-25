package localwearable.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FrameDecoderTest {
    private val decoder = FrameDecoder(PLUS_10)

    @Test
    fun `decodes the shared fixtures`() {
        val sleep = listOf(SleepStage.Awake, SleepStage.Light, SleepStage.Deep, SleepStage.Unknown(0x42))
        val expected =
            mapOf(
                "rx_activity" to Frame.Activity(FIXTURE_TIME, steps = 1234, distanceMetres = 900, kcal = 45),
                "rx_battery" to Frame.Battery(75),
                "rx_status" to Frame.Status("02:00:00:00:00:01", "00010056V114"),
                "rx_steps" to Frame.StepBlock(FIXTURE_TIME, listOf(0, 5) + List(12) { 0 } + 255),
                "rx_sleep" to Frame.SleepBlock(FIXTURE_TIME, sleep + List(11) { SleepStage.Awake }),
                "rx_live_heart_rate" to Frame.LiveHeartRate(FIXTURE_TIME, 72),
                "rx_live_heart_rate_warming_up" to Frame.LiveHeartRate(FIXTURE_TIME, null),
                "rx_heart_rate_header" to Frame.HeartRateHeader(4),
                "rx_heart_rate_segment" to Frame.HeartRateSegment(1, FIXTURE_TIME, blocks = 1),
                "rx_heart_rate_block" to Frame.HeartRateBlock(FIXTURE_TIME, 3, (60..71).toList()),
                "rx_heart_rate_block_empty" to Frame.HeartRateBlock(FIXTURE_TIME, 4, List(12) { 0xFF }),
                "rx_heart_rate_end" to Frame.HeartRateEnd,
                "rx_measurement" to Frame.Measurement(80, 105, 64, 99, 5, null, null),
                "rx_measurement_warming_up" to Frame.Measurement(null, null, null, null, null, null, null),
                "rx_measurement_complete" to Frame.MeasurementComplete,
                "rx_steps_refused" to Frame.Refused(0x10),
                "rx_heart_rate_refused" to Frame.Refused(0x16),
                "rx_unknown" to Frame.Unknown("ee01" + "00".repeat(18)),
            )
        assertEquals(Fixtures.names.filter { it.startsWith("rx_") }.toSet(), expected.keys)
        expected.forEach { (name, frame) -> assertEquals(frame, decoder.decode(Fixtures[name]), name) }
    }

    @Test
    fun `recognises echoed settings`() {
        assertEquals(Frame.Accepted(0x01), decoder.decode(Fixtures["tx_time_sync_plus10"]))
        assertEquals(Frame.Accepted(0x19), decoder.decode(Fixtures["tx_auto_logging_5min"]))
    }

    @Test
    fun `never throws on malformed frames`() {
        for (size in 0..19) assertIs<Frame.Unknown>(decoder.decode(ByteArray(size) { 0x03 }))
        for (opcode in 0..255) decoder.decode(ByteArray(20) { if (it == 0) opcode.toByte() else -1 })
    }

    @Test
    fun `a heart rate block is one reading`() {
        fun bpm(vararg values: Int) = Frame.HeartRateBlock(FIXTURE_TIME, 0, values.toList()).bpm
        assertEquals(80, bpm(80, 74, 80, 0))
        assertEquals(null, bpm(0, 0))
        assertEquals(null, bpm(0xFF, 0xFF, 0xFF), "the ring fills empty slots with FF too")
        assertEquals(70, bpm(0xFF, 70, 0xFF))
        assertEquals(null, decoder.decode(Fixtures["rx_heart_rate_block_empty"]).let { (it as Frame.HeartRateBlock).bpm })
    }

    @Test
    fun `leaves out unfinished minutes`() {
        val block = Frame.StepBlock(FIXTURE_TIME, listOf(7, 8, 9))
        assertEquals(
            mapOf(FIXTURE_TIME to 7, FIXTURE_TIME.plusSeconds(60) to 8),
            block.finishedMinutes(now = FIXTURE_TIME.plusSeconds(179)),
        )
    }
}
