package localwearable.protocol

import java.time.Instant

/**
 * A frame that is safe to write to a ring.
 *
 * Commands can only be built by the functions below, so anything without one, such as
 * unbinding, can't be sent. Adding an opcode needs human approval; see CLAUDE.md.
 */
public class Command private constructor(
    opcode: Int,
    payload: ByteArray,
) {
    private val frame: ByteArray

    init {
        require(payload.size < RingGatt.FRAME_LENGTH) { "payload too long" }
        frame = (byteArrayOf(opcode.toByte()) + payload).copyOf(RingGatt.FRAME_LENGTH)
    }

    public fun toByteArray(): ByteArray = frame.copyOf()

    override fun equals(other: Any?): Boolean = other is Command && frame.contentEquals(other.frame)

    override fun hashCode(): Int = frame.contentHashCode()

    /** Names only the opcode, because payloads can hold personal details. */
    override fun toString(): String = "Command(0x%02x)".format(frame[0])

    public enum class Measurement(
        internal val code: Int,
    ) {
        BLOOD_PRESSURE(1),
        SPO2(2),
        STRESS(4),
    }

    public companion object {
        public fun timeSync(
            now: Instant,
            clock: RingClock,
        ): Command {
            val offsetSeconds = clock.offset.totalSeconds
            require(offsetSeconds % 3600 == 0) { "part-hour UTC offsets are untested on this ring" }
            return Command(0x01, u32(clock.toRingSeconds(now)) + (offsetSeconds / 3600).toByte())
        }

        public fun userProfile(
            age: Int,
            male: Boolean,
            heightCm: Int,
            weightKg: Int,
        ): Command {
            require(age in 1..127) { "age out of range" }
            require(heightCm in 1..255) { "height out of range" }
            require(weightKg in 1..255) { "weight out of range" }
            return Command(0x02, bytes(age or (if (male) 0x80 else 0), heightCm, weightKg))
        }

        public fun requestActivity(): Command = Command(0x03, bytes())

        public fun requestStatus(): Command = Command(0x0C, bytes())

        /** Asks for steps and sleep. [day] 0 is today. */
        public fun requestStepHistory(day: Int): Command = Command(0x10, bytes(checkedDay(day)))

        /** Asks for heart rate. [day] 0 is today. */
        public fun requestHeartRateHistory(day: Int): Command = Command(0x16, bytes(checkedDay(day)))

        public fun startHeartRate(): Command = Command(0x14, bytes())

        public fun stopHeartRate(): Command = Command(0x15, bytes())

        /** Logs around the clock, every [cadenceMinutes]. */
        public fun autoLogging(
            enabled: Boolean,
            cadenceMinutes: Int,
        ): Command {
            require(cadenceMinutes in 1..60) { "cadence out of range" }
            return Command(0x19, bytes(0, 0, 23, 59, if (enabled) 1 else 0, cadenceMinutes, 1))
        }

        public fun stepGoal(steps: Int): Command {
            require(steps > 0) { "goal out of range" }
            return Command(0x1A, u32(steps.toLong()))
        }

        public fun requestCapabilities(): Command = Command(0x20, bytes())

        /** [tag] is a language tag such as `en-US`. */
        public fun locale(tag: String): Command = Command(0x21, ascii(tag))

        public fun startMeasurement(type: Measurement): Command = Command(0x23, bytes(type.code))

        public fun stopMeasurement(): Command = Command(0x23, bytes(0))

        public fun calibrateBloodPressure(
            systolic: Int,
            diastolic: Int,
        ): Command {
            require(diastolic in 30..200 && systolic in 50..300 && diastolic < systolic) { "pressure out of range" }
            return Command(0x33, u16(systolic) + u16(diastolic))
        }

        public fun keepAlive(): Command = Command(0x3A, bytes())

        public fun appIdentifier(name: String): Command = Command(0x48, ascii(name))

        private fun checkedDay(day: Int): Int = day.also { require(it in 0..6) { "day must be 0 to 6" } }

        private fun ascii(text: String): ByteArray {
            require(text.length in 1..18 && text.all { it in ' '..'~' }) { "need 1 to 18 ASCII characters" }
            return text.toByteArray(Charsets.US_ASCII)
        }

        private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        private fun u16(value: Int) = bytes(value, value shr 8)

        private fun u32(value: Long) = ByteArray(4) { (value shr (8 * it)).toByte() }
    }
}
