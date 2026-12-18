package io.github.seanlmccullough.localwearable.health

import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import java.time.Instant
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
}
