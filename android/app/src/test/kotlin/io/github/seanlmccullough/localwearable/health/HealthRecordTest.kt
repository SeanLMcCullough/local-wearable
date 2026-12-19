package io.github.seanlmccullough.localwearable.health

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.Stage
import io.github.seanlmccullough.localwearable.overview.StageRun
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.RecordingKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private val AT: Instant = Instant.parse("2026-01-15T02:00:00Z")

class HealthRecordTest {
    private fun record(
        metric: Metric,
        value: Int,
    ) = Reading(1, metric, AT.epochSecond, value).toRecord(ZoneId.of("Australia/Sydney"), version = 5)

    @Test
    fun `heart rate is one sample at its own time and local offset`() {
        val record = assertIs<HeartRateRecord>(record(Metric.HEART_RATE, 72))
        assertEquals(listOf(HeartRateRecord.Sample(AT, 72)), record.samples)
        assertEquals(ZoneOffset.ofHours(11), record.startZoneOffset)
    }

    @Test
    fun `steps cover their minute`() {
        val record = assertIs<StepsRecord>(record(Metric.STEPS, 90))
        assertEquals(60, record.endTime.epochSecond - record.startTime.epochSecond)
        assertEquals(90, record.count)
    }

    @Test
    fun `the same reading always has the same id, and a newer write wins`() {
        val metadata = assertIs<OxygenSaturationRecord>(record(Metric.BLOOD_OXYGEN, 98)).metadata
        assertEquals("BLOOD_OXYGEN-${AT.epochSecond}", metadata.clientRecordId)
        assertEquals(5, metadata.clientRecordVersion)
        assertEquals(Device.TYPE_RING, metadata.device?.type)
    }

    @Test
    fun `impossible values and unshared metrics are left out`() {
        assertNull(record(Metric.HEART_RATE, 0))
        assertNull(record(Metric.STEPS, 0))
        assertNull(record(Metric.BLOOD_OXYGEN, 101))
        assertNull(record(Metric.SLEEP_STAGE, 40))
    }

    @Test
    fun `a night is one session that only tells asleep from awake`() {
        val from = AT.epochSecond
        val night =
            Night(
                listOf(
                    StageRun(Stage.LIGHT, from, from + 600),
                    StageRun(Stage.DEEP, from + 600, from + 1200),
                    StageRun(Stage.AWAKE, from + 1200, from + 1500),
                    StageRun(Stage.OTHER, from + 1500, from + 3600),
                ),
            )
        val record = night.toRecord(LocalDate.of(2026, 1, 15), ZoneId.of("Australia/Sydney"), version = 5)
        assertEquals(AT to AT.plusSeconds(3600), record.startTime to record.endTime)
        assertEquals("SLEEP-2026-01-15", record.metadata.clientRecordId)
        assertEquals(
            listOf(
                SleepSessionRecord.Stage(AT, AT.plusSeconds(1200), SleepSessionRecord.STAGE_TYPE_SLEEPING),
                SleepSessionRecord.Stage(AT.plusSeconds(1200), AT.plusSeconds(1500), SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepSessionRecord.Stage(AT.plusSeconds(1500), AT.plusSeconds(3600), SleepSessionRecord.STAGE_TYPE_SLEEPING),
            ),
            record.stages,
        )
    }

    private fun exercise(
        seconds: Long?,
        activity: String?,
    ) = Recording(1, RecordingKind.EXERCISE, AT.epochSecond, AT.epochSecond + 7200, 0, seconds?.let { AT.epochSecond + it }, activity)
        .toRecord(ZoneId.of("Australia/Sydney"), version = 5)

    @Test
    fun `exercise keeps its kind`() {
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, exercise(1800, "RUN")?.exerciseType)
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT, exercise(1800, "FROM_A_NEWER_VERSION")?.exerciseType)
        assertEquals(AT.plusSeconds(1800), exercise(1800, "RUN")?.endTime)
    }

    @Test
    fun `unfinished and accidental exercise is left out`() {
        assertNull(exercise(null, "RUN"))
        assertNull(exercise(59, "RUN"))
    }
}
