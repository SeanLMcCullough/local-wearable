package io.github.seanlmccullough.localwearable.health

import android.content.Context
import android.os.RemoteException
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Percentage
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.Stage
import io.github.seanlmccullough.localwearable.recording.Activity
import io.github.seanlmccullough.localwearable.recording.Recording
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass

/** What can be shared, each with its own permission. */
enum class HealthKind(
    val record: KClass<out Record>,
    /** Null for what is worked out from several readings. */
    val metric: Metric? = null,
) {
    HEART_RATE(HeartRateRecord::class, Metric.HEART_RATE),
    STEPS(StepsRecord::class, Metric.STEPS),
    BLOOD_OXYGEN(OxygenSaturationRecord::class, Metric.BLOOD_OXYGEN),
    SLEEP(SleepSessionRecord::class),
    EXERCISE(ExerciseSessionRecord::class),
    ;

    val permission: String = HealthPermission.getWritePermission(record)
}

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
    suspend fun shared(): Set<HealthKind> {
        if (availability != Availability.READY) return emptySet()
        val granted = client.permissionController.getGrantedPermissions()
        return HealthKind.entries.filter { it.permission in granted }.toSet()
    }

    /** Writing something again replaces it. */
    suspend fun write(readings: List<Reading>) = insert { zone, version -> readings.mapNotNull { it.toRecord(zone, version) } }

    suspend fun write(
        day: LocalDate,
        night: Night,
    ) = insert { zone, version -> listOf(night.toRecord(day, zone, version)) }

    suspend fun write(exercise: Recording) = insert { zone, version -> listOfNotNull(exercise.toRecord(zone, version)) }

    private suspend fun insert(records: (ZoneId, version: Long) -> List<Record>) {
        records(ZoneId.systemDefault(), Instant.now().epochSecond).takeIf { it.isNotEmpty() }?.let { client.insertRecords(it) }
    }

    /** Reports a failure to [log], because the person can still delete it in Health Connect. */
    suspend fun tryDelete(
        exercise: Recording,
        log: (String) -> Unit,
    ) {
        try {
            if (HealthKind.EXERCISE !in shared()) return
            client.deleteRecords(
                ExerciseSessionRecord::class,
                recordIdsList = emptyList(),
                clientRecordIdsList = listOf(exercise.healthId),
            )
        } catch (e: IOException) {
            log("Couldn't delete exercise from Health Connect: ${e.message}")
        } catch (e: RemoteException) {
            log("Couldn't delete exercise from Health Connect: ${e.message}")
        } catch (e: IllegalStateException) {
            log("Couldn't delete exercise from Health Connect: ${e.message}")
        } catch (e: SecurityException) {
            log("Couldn't delete exercise from Health Connect: ${e.message}")
        }
    }

    /** Health Connect only lets an app delete what it wrote itself. */
    suspend fun deleteEverythingWeShared() {
        val always = TimeRangeFilter.before(Instant.now() + Duration.ofDays(1))
        shared().forEach { client.deleteRecords(it.record, always) }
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

private fun metadata(
    id: String,
    version: Long,
) = Metadata.autoRecorded(Device(Device.TYPE_RING), id, version)

/** Doesn't tell light sleep from deep, because what the ring means by its codes isn't confirmed. */
internal fun Night.toRecord(
    day: LocalDate,
    zone: ZoneId,
    version: Long,
): SleepSessionRecord {
    val start = Instant.ofEpochSecond(from)
    val end = Instant.ofEpochSecond(until)
    val stages = mutableListOf<SleepSessionRecord.Stage>()
    for (run in runs) {
        val type = if (run.stage == Stage.AWAKE) SleepSessionRecord.STAGE_TYPE_AWAKE else SleepSessionRecord.STAGE_TYPE_SLEEPING
        val last = stages.lastOrNull()
        val from = if (last?.stage == type) stages.removeAt(stages.lastIndex).startTime else Instant.ofEpochSecond(run.from)
        stages += SleepSessionRecord.Stage(from, Instant.ofEpochSecond(run.until), type)
    }
    return SleepSessionRecord(
        startTime = start,
        startZoneOffset = zone.rules.getOffset(start),
        endTime = end,
        endZoneOffset = zone.rules.getOffset(end),
        // The same for every version of a night, because the ring reports the end of it later.
        metadata = metadata("SLEEP-$day", version),
        stages = stages,
    )
}

private val Recording.healthId: String get() = "EXERCISE-$startedAt"

/** Null for one stopped straight away. */
internal fun Recording.toRecord(
    zone: ZoneId,
    version: Long,
): ExerciseSessionRecord? {
    val start = Instant.ofEpochSecond(startedAt)
    val end = Instant.ofEpochSecond(endedAt ?: return null)
    if (Duration.between(start, end) < Duration.ofMinutes(1)) return null
    return ExerciseSessionRecord(
        startTime = start,
        startZoneOffset = zone.rules.getOffset(start),
        endTime = end,
        endZoneOffset = zone.rules.getOffset(end),
        metadata = Metadata.activelyRecorded(Device(Device.TYPE_RING), healthId, version),
        exerciseType =
            when (Activity.of(activity)) {
                Activity.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
                Activity.RUN -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
                Activity.RIDE -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
                Activity.WEIGHTS -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
                Activity.OTHER -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
            },
    )
}
