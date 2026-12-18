package localwearable.protocol

import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CommandTest {
    @Test
    fun `encodes the shared fixtures`() {
        val minus5 = RingClock(ZoneOffset.ofHours(-5))
        val commands =
            mapOf(
                "tx_time_sync_plus10" to Command.timeSync(FIXTURE_TIME, PLUS_10),
                "tx_time_sync_minus5" to Command.timeSync(Instant.parse("2026-01-02T08:04:05Z"), minus5),
                "tx_auto_logging_5min" to Command.autoLogging(enabled = true, cadenceMinutes = 5),
                "tx_step_history_day1" to Command.requestStepHistory(1),
                "tx_heart_rate_history_day1" to Command.requestHeartRateHistory(1),
                "tx_measure_spo2" to Command.startMeasurement(Command.Measurement.SPO2),
                "tx_keep_alive" to Command.keepAlive(),
            )
        assertEquals(Fixtures.names.filter { it.startsWith("tx_") }.toSet(), commands.keys)
        commands.forEach { (name, command) -> assertContentEquals(Fixtures[name], command.toByteArray(), name) }
    }

    @Test
    fun `encodes the remaining commands`() {
        fun assertFrame(
            hex: String,
            command: Command,
        ) = assertEquals(hex.padEnd(40, '0'), command.toByteArray().joinToString("") { "%02x".format(it) })

        assertFrame("02a8b446", Command.userProfile(age = 40, male = true, heightCm = 180, weightKg = 70))
        assertFrame("0228b446", Command.userProfile(age = 40, male = false, heightCm = 180, weightKg = 70))
        assertFrame("1a1027", Command.stepGoal(10_000))
        assertFrame("21656e2d5553", Command.locale("en-US"))
        assertFrame("3378005000", Command.calibrateBloodPressure(systolic = 120, diastolic = 80))
        assertFrame("4852696e67", Command.appIdentifier("Ring"))
    }

    @Test
    fun `rejects values the ring cannot represent`() {
        val halfHour = RingClock(ZoneOffset.ofHoursMinutes(9, 30))
        assertFailsWith<IllegalArgumentException> { Command.timeSync(FIXTURE_TIME, halfHour) }
        assertFailsWith<IllegalArgumentException> { Command.requestStepHistory(7) }
        assertFailsWith<IllegalArgumentException> { Command.requestHeartRateHistory(-1) }
        assertFailsWith<IllegalArgumentException> { Command.autoLogging(enabled = true, cadenceMinutes = 0) }
        assertFailsWith<IllegalArgumentException> { Command.appIdentifier("x".repeat(19)) }
        assertFailsWith<IllegalArgumentException> { Command.locale("\u00e9") }
        assertFailsWith<IllegalArgumentException> { Command.calibrateBloodPressure(systolic = 80, diastolic = 120) }
    }

    @Test
    fun `callers cannot alter a command`() {
        val command = Command.keepAlive()
        command.toByteArray()[0] = 0x4B
        assertEquals(0x3A, command.toByteArray()[0])
    }
}
