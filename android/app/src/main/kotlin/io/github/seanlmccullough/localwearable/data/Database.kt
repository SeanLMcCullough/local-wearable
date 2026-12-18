package io.github.seanlmccullough.localwearable.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Stored by name, so renaming one needs a migration. */
enum class Metric {
    HEART_RATE,
    STEPS,

    /** The ring's own stage code, one per minute. */
    SLEEP_STAGE,
}

/** The key makes saving the same reading twice harmless. [at] is UTC epoch seconds. */
@Entity(
    tableName = "reading",
    primaryKeys = ["ring", "metric", "at"],
    indices = [Index("metric", "at")],
)
data class Reading(
    val ring: String,
    val metric: Metric,
    val at: Long,
    val value: Int,
)

@Entity(tableName = "ring")
data class Ring(
    @PrimaryKey val address: String,
    val name: String,
    val firmware: String? = null,
    val batteryPercent: Int? = null,
    /** UTC offset last sent to the ring, needed to read its timestamps. */
    val clockOffsetSeconds: Int? = null,
    /** Start of the last sync that read everything, in UTC epoch seconds. */
    val lastSyncedAt: Long? = null,
)

data class MetricSummary(
    val metric: Metric,
    val count: Int,
    val earliest: Long,
    val latest: Long,
)

data class Range(
    val min: Int,
    val max: Int,
)

@Dao
abstract class WearableDao {
    @Query("SELECT * FROM ring LIMIT 1")
    abstract fun observeRing(): Flow<Ring?>

    @Query("SELECT * FROM ring LIMIT 1")
    abstract suspend fun ring(): Ring?

    @Query("SELECT * FROM reading WHERE metric = :metric ORDER BY at DESC LIMIT 1")
    abstract fun observeLatest(metric: Metric): Flow<Reading?>

    @Query("SELECT * FROM reading WHERE metric = :metric AND at >= :from AND at < :until ORDER BY at")
    abstract fun observeReadings(
        metric: Metric,
        from: Long,
        until: Long,
    ): Flow<List<Reading>>

    @Query("SELECT MAX(at) FROM reading WHERE ring = :ring AND metric = :metric")
    abstract suspend fun latestAt(
        ring: String,
        metric: Metric,
    ): Long?

    @Query("SELECT COALESCE(SUM(value), 0) FROM reading WHERE metric = :metric AND at >= :since")
    abstract fun observeTotal(
        metric: Metric,
        since: Long,
    ): Flow<Int>

    @Query(
        "SELECT MIN(value) AS min, MAX(value) AS max FROM reading " +
            "WHERE metric = :metric AND at >= :since GROUP BY metric",
    )
    abstract fun observeRange(
        metric: Metric,
        since: Long,
    ): Flow<Range?>

    @Query("SELECT metric, COUNT(*) AS count, MIN(at) AS earliest, MAX(at) AS latest FROM reading GROUP BY metric")
    abstract suspend fun summary(): List<MetricSummary>

    @Upsert
    protected abstract suspend fun upsert(ring: Ring)

    @Upsert
    protected abstract suspend fun upsert(readings: List<Reading>)

    @Query("DELETE FROM ring WHERE address != :address")
    protected abstract suspend fun forgetOthers(address: String)

    /** This phone follows one ring at a time. Readings from earlier rings are kept. */
    @Transaction
    open suspend fun pair(ring: Ring) {
        forgetOthers(ring.address)
        if (ring()?.address != ring.address) upsert(ring)
    }

    @Transaction
    open suspend fun save(
        ring: Ring,
        readings: List<Reading>,
    ) {
        upsert(readings)
        // The user may have paired a different ring while this sync was running.
        if (ring()?.address == ring.address) upsert(ring)
    }
}

@Database(entities = [Reading::class, Ring::class], version = 1)
abstract class WearableDatabase : RoomDatabase() {
    abstract fun dao(): WearableDao
}
