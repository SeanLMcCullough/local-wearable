package io.github.seanlmccullough.localwearable.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Percentage
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.reflect.KClass

/**
 * Android's shared health store. The person decides what to share on Android's own permission
 * screen, so there is no separate on-off setting here that could disagree with it.
 */
class HealthConnect(
    private val context: Context,
) {
    enum class Availability {
        READY,
        NEEDS_UPDATE,
        UNAVAILABLE,
    }

    val availability: Availability
        get() =
            when (HealthConnectClient.getSdkStatus(context)) {
                HealthConnectClient.SDK_AVAILABLE -> Availability.READY
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> Availability.NEEDS_UPDATE
                else -> Availability.UNAVAILABLE
            }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    /** What the person currently allows. */
    suspend fun sharedMetrics(): Set<Metric> {
        if (availability != Availability.READY) return emptySet()
        val granted = client.permissionController.getGrantedPermissions()
        return PERMISSIONS.filterValues { it in granted }.keys
    }

    /** Writing a reading again replaces it. */
    suspend fun write(readings: List<Reading>) {
        val now = Instant.now()
        client.insertRecords(readings.mapNotNull { it.toRecord(ZoneId.systemDefault(), version = now.epochSecond) })
    }

    /** Health Connect only lets an app delete what it wrote itself. */
    suspend fun deleteEverythingWeShared() {
        val shared = sharedMetrics()
        val always = TimeRangeFilter.before(Instant.now() + Duration.ofDays(1))
        RECORD_TYPES.filterKeys { it in shared }.values.forEach { client.deleteRecords(it, always) }
    }

    companion object {
        private val RECORD_TYPES: Map<Metric, KClass<out Record>> =
            mapOf(
                Metric.HEART_RATE to HeartRateRecord::class,
                Metric.STEPS to StepsRecord::class,
                Metric.BLOOD_OXYGEN to OxygenSaturationRecord::class,
            )

        val PERMISSIONS: Map<Metric, String> = RECORD_TYPES.mapValues { HealthPermission.getWritePermission(it.value) }
    }
}

/** Null for anything Health Connect wouldn't accept, or that we don't share. */
internal fun Reading.toRecord(
    zone: ZoneId,
    version: Long,
): Record? {
    val start = Instant.ofEpochSecond(at)
    val offset = zone.rules.getOffset(start)
    // Without the ring in the ID, readings aren't doubled up if the app is reinstalled.
    val metadata = { build: (Device, String, Long) -> Metadata -> build(Device(Device.TYPE_RING), "${metric.name}-$at", version) }
    return when (metric) {
        Metric.HEART_RATE -> {
            if (value !in 1..300) return null
            val sample = HeartRateRecord.Sample(start, value.toLong())
            HeartRateRecord(start, offset, start.plusSeconds(1), offset, listOf(sample), metadata(Metadata::autoRecorded))
        }

        Metric.STEPS -> {
            if (value < 1) return null
            StepsRecord(start, offset, start.plusSeconds(60), offset, value.toLong(), metadata(Metadata::autoRecorded))
        }

        Metric.BLOOD_OXYGEN -> {
            if (value !in 1..100) return null
            OxygenSaturationRecord(start, offset, Percentage(value.toDouble()), metadata(Metadata::activelyRecorded))
        }

        Metric.SLEEP_STAGE -> {
            null
        }
    }
}
