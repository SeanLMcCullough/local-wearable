package localwearable.protocol

/** Decodes notifications. Never throws: anything unrecognised becomes [Frame.Unknown]. */
public class FrameDecoder(
    private val clock: RingClock,
) {
    public fun decode(data: ByteArray): Frame {
        if (data.size != RingGatt.FRAME_LENGTH) return unknown(data)
        return when (data.u8(0)) {
            0x01, 0x19 -> Frame.Accepted(data.u8(0))
            0x03 -> Frame.Activity(data.time(1), data.u32(5), data.u32(9), data.u32(13))
            0x0B -> Frame.Battery(data.u8(1))
            0x0C -> status(data)
            0x10 -> Frame.StepBlock(data.time(1), data.u8s(5..19))
            0x11 -> Frame.SleepBlock(data.time(1), data.u8s(5..19).map(::sleepStage))
            0x14 -> Frame.LiveHeartRate(data.time(1), data.reading(5))
            0x16 -> heartRateHistory(data)
            0x24 -> measurement(data)
            0x28 -> Frame.MeasurementComplete
            0x90, 0x96 -> Frame.Refused(data.u8(0) and 0x7F)
            else -> unknown(data)
        }
    }

    private fun status(data: ByteArray) =
        Frame.Status(
            address = data.u8s(3..8).joinToString(":") { "%02X".format(it) },
            firmware = "%04X%04XV%d".format(data.u16(9), data.u16(11), data.u16(1)),
        )

    private fun heartRateHistory(data: ByteArray): Frame =
        when (data.u8(1)) {
            0xF0 -> Frame.HeartRateHeader(data.u16(6))
            0xAA -> Frame.HeartRateSegment(data.u8(2), data.time(3), data.u8(7))
            0xA0 -> Frame.HeartRateBlock(data.time(2), data.u16(6), data.u8s(8..19))
            0xFF -> Frame.HeartRateEnd
            else -> unknown(data)
        }

    private fun measurement(data: ByteArray) =
        Frame.Measurement(
            bpm = data.reading(1),
            systolicEstimate = data.reading(2),
            diastolicEstimate = data.reading(3),
            spo2 = data.reading(4),
            fatigue = data.reading(5),
            stress = data.reading(6),
            // Byte 7 is "blood sugar", which an optical ring can't measure, so it is ignored.
            hrvMillis = data.reading(8),
        )

    private fun sleepStage(code: Int): SleepStage =
        listOf(SleepStage.Awake, SleepStage.Light, SleepStage.Deep).find { it.code == code } ?: SleepStage.Unknown(code)

    private fun unknown(data: ByteArray) = Frame.Unknown(data.joinToString("") { "%02x".format(it) })

    private fun ByteArray.time(at: Int) = clock.toInstant(u32(at))
}

private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

private fun ByteArray.u8s(range: IntRange): List<Int> = range.map(::u8)

private fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)

private fun ByteArray.u32(at: Int): Long = u16(at).toLong() or (u16(at + 2).toLong() shl 16)

/** 0 and FF both mean the ring has no value yet. */
private fun ByteArray.reading(at: Int): Int? = u8(at).takeIf { it != 0 && it != 0xFF }
