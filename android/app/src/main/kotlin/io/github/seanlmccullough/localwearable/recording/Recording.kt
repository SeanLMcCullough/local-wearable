package io.github.seanlmccullough.localwearable.recording

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.seanlmccullough.localwearable.data.Metric
import kotlinx.coroutines.flow.Flow

/** Stored by name. */
enum class RecordingKind {
    SLEEP,
    EXERCISE,
}

/** A period the person chose to measure closely. Times are UTC epoch seconds. */
@Entity(tableName = "recording")
data class Recording(
    /** [io.github.seanlmccullough.localwearable.data.Ring.id] */
    val ring: Long,
    val kind: RecordingKind,
    val startedAt: Long,
    /** When it stops by itself. */
    val plannedUntil: Long,
    /** Seconds between blood oxygen readings, or 0 for none. */
    val oxygenEvery: Int,
    /** Null while it is running. */
    val endedAt: Long? = null,
    /** The kind of exercise, by name. */
    val activity: String? = null,
    val batteryAtStart: Int? = null,
    val batteryAtEnd: Int? = null,
    /** How often the connection was lost. */
    val drops: Int = 0,
    /** Blood oxygen readings the ring gave up on. */
    val missedOxygen: Int = 0,
    val note: String = "",
    /** Whether everyday charts have been given a summary of it. */
    val isMerged: Boolean = false,
    /** Whether Health Connect has it. Only for exercise. */
    @ColumnInfo(defaultValue = "0") val isInHealth: Boolean = false,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

/**
 * One minute of one kind of reading: a byte for each second, 0 where there is none. A night is a few
 * hundred of these instead of tens of thousands of rows, which keeps backups small.
 */
@Entity(tableName = "recording_minute", primaryKeys = ["recording", "metric", "minute"])
class RecordingMinute(
    /** [Recording.id] */
    val recording: Long,
    val metric: Metric,
    /** UTC epoch minutes. */
    val minute: Long,
    val values: ByteArray,
)

/** One value at a UTC epoch second. */
data class Sample(
    val at: Long,
    val value: Int,
)

fun List<RecordingMinute>.samples(metric: Metric): List<Sample> =
    filter { it.metric == metric }.sortedBy { it.minute }.flatMap { row ->
        row.values.asList().mapIndexedNotNull { second, value ->
            if (value.toInt() == 0) null else Sample(row.minute * 60 + second, value.toInt() and 0xFF)
        }
    }

@Dao
abstract class RecordingDao {
    @Insert
    abstract suspend fun add(recording: Recording): Long

    @Query("UPDATE recording SET endedAt = :at WHERE id = :id")
    abstract suspend fun end(
        id: Long,
        at: Long,
    )

    @Query("UPDATE recording SET batteryAtStart = COALESCE(batteryAtStart, :percent), batteryAtEnd = :percent WHERE id = :id")
    abstract suspend fun setBattery(
        id: Long,
        percent: Int,
    )

    @Query("UPDATE recording SET drops = drops + 1 WHERE id = :id")
    abstract suspend fun addDrop(id: Long)

    @Query("UPDATE recording SET missedOxygen = missedOxygen + 1 WHERE id = :id")
    abstract suspend fun addMissedOxygen(id: Long)

    @Query("UPDATE recording SET isMerged = 1 WHERE id = :id")
    abstract suspend fun setMerged(id: Long)

    @Query("SELECT * FROM recording WHERE kind = 'EXERCISE' AND endedAt IS NOT NULL AND NOT isInHealth")
    abstract suspend fun exerciseWaitingForHealth(): List<Recording>

    @Query("UPDATE recording SET isInHealth = 1 WHERE id = :id")
    abstract suspend fun markInHealth(id: Long)

    @Query("SELECT * FROM recording WHERE id = :id")
    abstract suspend fun find(id: Long): Recording?

    @Query("SELECT * FROM recording WHERE id = :id")
    abstract fun observe(id: Long): Flow<Recording?>

    @Query("SELECT * FROM recording ORDER BY startedAt DESC")
    abstract fun observeAll(): Flow<List<Recording>>

    @Query("SELECT * FROM recording WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    abstract suspend fun running(): Recording?

    @Query("SELECT * FROM recording WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    abstract fun observeRunning(): Flow<Recording?>

    @Query("SELECT * FROM recording WHERE endedAt IS NOT NULL AND NOT isMerged")
    abstract suspend fun notMerged(): List<Recording>

    @Query(
        "SELECT * FROM recording WHERE kind = :kind AND endedAt IS NOT NULL AND startedAt < :before " +
            "ORDER BY startedAt DESC LIMIT :limit",
    )
    abstract suspend fun earlier(
        kind: RecordingKind,
        before: Long,
        limit: Int,
    ): List<Recording>

    @Query("SELECT * FROM recording_minute WHERE recording = :recording")
    abstract suspend fun minutes(recording: Long): List<RecordingMinute>

    @Query("SELECT * FROM recording_minute WHERE recording = :recording AND metric = :metric AND minute = :minute")
    abstract suspend fun minute(
        recording: Long,
        metric: Metric,
        minute: Long,
    ): RecordingMinute?

    @Query("SELECT MAX(minute) FROM recording_minute WHERE recording = :recording")
    abstract suspend fun lastMinute(recording: Long): Long?

    @Query("SELECT * FROM recording ORDER BY startedAt DESC LIMIT 10")
    abstract suspend fun recent(): List<Recording>

    @Query("SELECT COUNT(DISTINCT minute) FROM recording_minute WHERE recording = :recording")
    abstract suspend fun minuteCount(recording: Long): Int

    @Upsert
    abstract suspend fun save(minutes: List<RecordingMinute>)

    @Query("UPDATE recording SET note = :note WHERE id = :id")
    abstract suspend fun setNote(
        id: Long,
        note: String,
    )

    @Query("DELETE FROM recording_minute WHERE recording = :id")
    protected abstract suspend fun deleteMinutes(id: Long)

    @Query("DELETE FROM recording WHERE id = :id")
    protected abstract suspend fun deleteOnly(id: Long)

    @Transaction
    open suspend fun delete(id: Long) {
        deleteMinutes(id)
        deleteOnly(id)
    }
}
