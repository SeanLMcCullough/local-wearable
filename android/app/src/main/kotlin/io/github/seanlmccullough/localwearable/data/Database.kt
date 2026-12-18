package io.github.seanlmccullough.localwearable.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Stored as [code], so never change or reuse one. */
enum class Metric(
    val code: Int,
) {
    HEART_RATE(1),
    STEPS(2),

    /** The ring's own stage code, one per minute. */
    SLEEP_STAGE(3),

    /** Percent. */
    BLOOD_OXYGEN(4),
}

class Converters {
    @TypeConverter
    fun toCode(metric: Metric): Int = metric.code

    @TypeConverter
    fun toMetric(code: Int): Metric = Metric.entries.first { it.code == code }
}

/**
 * The key makes saving the same reading twice harmless. [at] is UTC epoch seconds.
 *
 * Kept to small numbers and one index, because Android backs up at most 25 MB per app.
 */
@Entity(tableName = "reading", primaryKeys = ["metric", "at", "ring"])
data class Reading(
    /** [Ring.id] */
    val ring: Long,
    val metric: Metric,
    val at: Long,
    val value: Int,
)

@Entity(tableName = "ring", indices = [Index("address", unique = true)])
data class Ring(
    val address: String,
    val name: String,
    val firmware: String? = null,
    val batteryPercent: Int? = null,
    /** UTC offset last sent to the ring, needed to read its timestamps. */
    val clockOffsetSeconds: Int? = null,
    /** Start of the last sync that read everything, in UTC epoch seconds. */
    val lastSyncedAt: Long? = null,
    /** This phone follows one ring at a time. Earlier ones stay, because readings refer to them. */
    val isCurrent: Boolean = true,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    @Query("SELECT * FROM ring WHERE isCurrent LIMIT 1")
    abstract fun observeRing(): Flow<Ring?>

    @Query("SELECT * FROM ring WHERE isCurrent LIMIT 1")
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
        ring: Long,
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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(ring: Ring)

    @Update
    protected abstract suspend fun update(ring: Ring)

    @Upsert
    abstract suspend fun save(readings: List<Reading>)

    @Query("UPDATE ring SET isCurrent = (address = :address)")
    protected abstract suspend fun setCurrent(address: String)

    @Transaction
    open suspend fun pair(
        address: String,
        name: String,
    ) {
        insert(Ring(address, name))
        setCurrent(address)
    }

    @Transaction
    open suspend fun save(
        ring: Ring,
        readings: List<Reading>,
    ) {
        save(readings)
        // The user may have paired a different ring while this sync was running.
        update(ring.copy(isCurrent = ring()?.id == ring.id))
    }
}

@Database(entities = [Reading::class, Ring::class], version = 2)
@TypeConverters(Converters::class)
abstract class WearableDatabase : RoomDatabase() {
    abstract fun dao(): WearableDao

    companion object {
        fun open(context: Context): WearableDatabase =
            Room
                .databaseBuilder(context, WearableDatabase::class.java, "wearable.db")
                .addMigrations(NUMERIC_KEYS)
                .build()

        /** Replaces text ring addresses and metric names in every reading with numbers. */
        private val NUMERIC_KEYS =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE ring RENAME TO old_ring")
                    db.execSQL("ALTER TABLE reading RENAME TO old_reading")
                    db.execSQL(
                        "CREATE TABLE ring (address TEXT NOT NULL, name TEXT NOT NULL, firmware TEXT, " +
                            "batteryPercent INTEGER, clockOffsetSeconds INTEGER, lastSyncedAt INTEGER, " +
                            "isCurrent INTEGER NOT NULL, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)",
                    )
                    db.execSQL("CREATE UNIQUE INDEX index_ring_address ON ring (address)")
                    db.execSQL(
                        "INSERT INTO ring (address, name, firmware, batteryPercent, clockOffsetSeconds, lastSyncedAt, isCurrent) " +
                            "SELECT address, name, firmware, batteryPercent, clockOffsetSeconds, lastSyncedAt, 1 FROM old_ring",
                    )
                    // Version 1 kept readings from earlier rings but not the rings themselves.
                    db.execSQL(
                        "INSERT OR IGNORE INTO ring (address, name, isCurrent) SELECT DISTINCT ring, ring, 0 FROM old_reading",
                    )
                    db.execSQL(
                        "CREATE TABLE reading (ring INTEGER NOT NULL, metric INTEGER NOT NULL, at INTEGER NOT NULL, " +
                            "value INTEGER NOT NULL, PRIMARY KEY(metric, at, ring))",
                    )
                    db.execSQL(
                        "INSERT INTO reading SELECT ring.id, " +
                            "CASE metric WHEN 'HEART_RATE' THEN 1 WHEN 'STEPS' THEN 2 WHEN 'SLEEP_STAGE' THEN 3 END, at, value " +
                            "FROM old_reading JOIN ring ON ring.address = old_reading.ring",
                    )
                    db.execSQL("DROP TABLE old_reading")
                    db.execSQL("DROP TABLE old_ring")
                }
            }
    }
}
