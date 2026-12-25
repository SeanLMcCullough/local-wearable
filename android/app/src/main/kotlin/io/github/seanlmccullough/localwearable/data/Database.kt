package io.github.seanlmccullough.localwearable.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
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
import io.github.seanlmccullough.localwearable.energy.Profile
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.RecordingDao
import io.github.seanlmccullough.localwearable.recording.RecordingMinute
import io.github.seanlmccullough.localwearable.sync.RECOMMENDED_HEART_RATE
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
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
    /** Whether Home Assistant has confirmed this value. */
    @ColumnInfo(defaultValue = "0") val isUploaded: Boolean = false,
    /** Whether Health Connect has this value. */
    @ColumnInfo(defaultValue = "0") val isInHealth: Boolean = false,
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
    /** Null until the person chooses one. */
    val finish: RingFinish? = null,
    /** When the newest sync ended, whether or not it worked, in UTC epoch seconds. */
    val lastTriedAt: Long? = null,
    /** Why the newest sync failed, or null if it worked. */
    val lastError: String? = null,
    /** Minutes between heart rate readings, as the person wants it. */
    @ColumnInfo(defaultValue = "6") val heartRateEvery: Int = RECOMMENDED_HEART_RATE,
    /** The same, as the ring last accepted it. Null if it never has. */
    val heartRateSetTo: Int? = null,
    /** When it accepted that, in UTC epoch seconds. */
    val heartRateSetAt: Long? = null,
    /** Worn next to the current ring to compare them. Its readings are kept apart, as [ComparedReading]. */
    @ColumnInfo(defaultValue = "0") val isExtra: Boolean = false,
    /** Anything older belongs to whoever wore it then. Null keeps everything. UTC epoch seconds. */
    val since: Long? = null,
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
    abstract suspend fun latest(metric: Metric): Reading?

    @Query("SELECT COALESCE(SUM(value), 0) FROM reading WHERE metric = :metric AND at >= :since")
    abstract suspend fun total(
        metric: Metric,
        since: Long,
    ): Int

    @Query("SELECT * FROM reading WHERE metric = :metric ORDER BY at DESC LIMIT 1")
    abstract fun observeLatest(metric: Metric): Flow<Reading?>

    /** Newest first. */
    @Query("SELECT * FROM reading WHERE metric = :metric ORDER BY at DESC LIMIT :count")
    abstract fun observeNewest(
        metric: Metric,
        count: Int,
    ): Flow<List<Reading>>

    @Query("SELECT * FROM reading WHERE metric = :metric AND at >= :from AND at < :until ORDER BY at")
    abstract fun observeReadings(
        metric: Metric,
        from: Long,
        until: Long,
    ): Flow<List<Reading>>

    @Query("SELECT * FROM ring WHERE isExtra LIMIT 1")
    abstract fun observeExtraRing(): Flow<Ring?>

    @Query("SELECT * FROM ring WHERE isExtra LIMIT 1")
    abstract suspend fun extraRing(): Ring?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun add(checkIn: CheckIn)

    /** From [fromDay], days since 1970, oldest first. */
    @Query("SELECT * FROM check_in WHERE day >= :fromDay ORDER BY day")
    abstract fun observeCheckIns(fromDay: Long): Flow<List<CheckIn>>

    @Query("SELECT * FROM check_in WHERE day >= :fromDay ORDER BY day")
    abstract suspend fun checkIns(fromDay: Long): List<CheckIn>

    @Query("SELECT * FROM check_in WHERE day = :day")
    abstract suspend fun checkIn(day: Long): CheckIn?

    @Query("SELECT COUNT(*) FROM check_in")
    abstract suspend fun checkInCount(): Int

    /** Heart rates the ring never measured, stored before they were recognised. */
    @Query("DELETE FROM reading WHERE metric = 1 AND (value < 25 OR value > 240)")
    abstract suspend fun deleteImpossibleHeartRates()

    @Query("DELETE FROM compared_reading WHERE metric = 1 AND (value < 25 OR value > 240)")
    abstract suspend fun deleteImpossibleComparedHeartRates()

    @Query("SELECT * FROM compared_reading WHERE metric = :metric AND at >= :from AND at < :until ORDER BY at")
    abstract fun observeCompared(
        metric: Metric,
        from: Long,
        until: Long,
    ): Flow<List<ComparedReading>>

    @Query("SELECT MAX(at) FROM compared_reading WHERE ring = :ring AND metric = :metric")
    abstract suspend fun latestComparedAt(
        ring: Long,
        metric: Metric,
    ): Long?

    @Query("SELECT * FROM pause WHERE ring = :ring")
    abstract suspend fun pauses(ring: Long): List<Pause>

    /** When the current ring was paused. Null if it isn't. */
    @Query("SELECT pause.startedAt FROM pause JOIN ring ON ring.id = pause.ring WHERE ring.isCurrent AND endedAt IS NULL LIMIT 1")
    abstract fun observePausedSince(): Flow<Long?>

    @Query("SELECT EXISTS (SELECT 1 FROM pause WHERE ring = :ring AND endedAt IS NULL)")
    abstract suspend fun isPaused(ring: Long): Boolean

    @Insert
    protected abstract suspend fun insert(pause: Pause)

    @Transaction
    open suspend fun pause(
        ring: Long,
        at: Long,
    ) {
        if (!isPaused(ring)) insert(Pause(ring, at))
    }

    @Query("UPDATE pause SET endedAt = :at WHERE ring = :ring AND endedAt IS NULL")
    abstract suspend fun resume(
        ring: Long,
        at: Long,
    )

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(readings: List<Reading>): List<Long>

    @Query(
        "UPDATE reading SET value = :value, isUploaded = 0, isInHealth = 0 " +
            "WHERE metric = :metric AND at = :at AND ring = :ring AND value != :value",
    )
    protected abstract suspend fun replace(
        ring: Long,
        metric: Metric,
        at: Long,
        value: Int,
    )

    /** Queues new and changed readings for upload, but not ones already saved. */
    @Transaction
    protected open suspend fun save(readings: List<Reading>) {
        insert(readings).forEachIndexed { i, rowId ->
            if (rowId == -1L) readings[i].run { replace(ring, metric, at, value) }
        }
    }

    @Query(
        "INSERT INTO reading (ring, metric, at, value) SELECT :ring, :metric, :at, :value " +
            "WHERE NOT EXISTS (SELECT 1 FROM reading WHERE metric = :metric AND at = :at)",
    )
    protected abstract suspend fun addIfMissing(
        ring: Long,
        metric: Metric,
        at: Long,
        value: Int,
    )

    /** Skips times that already have a reading, even from another ring, so nothing is counted twice. */
    @Transaction
    open suspend fun addMissing(readings: List<Reading>) = readings.forEach { addIfMissing(it.ring, it.metric, it.at, it.value) }

    /** When the first reading of all was taken. */
    @Query("SELECT MIN(at) FROM reading")
    abstract suspend fun firstAt(): Long?

    @Query("SELECT COUNT(*) FROM reading")
    abstract suspend fun count(): Int

    @Query("SELECT * FROM ring")
    abstract suspend fun rings(): List<Ring>

    @Query("SELECT * FROM reading WHERE metric = :metric AND at >= :from AND at < :until ORDER BY at")
    abstract suspend fun readings(
        metric: Metric,
        from: Long,
        until: Long,
    ): List<Reading>

    /** Follows the key's own order, so every page is equally quick. */
    @Query(
        "SELECT * FROM reading WHERE metric = :metric AND at >= :from AND at < :until " +
            "AND (at > :afterAt OR (at = :afterAt AND ring > :afterRing)) ORDER BY at, ring LIMIT :limit",
    )
    abstract suspend fun page(
        metric: Metric,
        from: Long,
        until: Long,
        afterAt: Long,
        afterRing: Long,
        limit: Int,
    ): List<Reading>

    @Query("SELECT * FROM profile")
    abstract suspend fun profile(): Profile?

    @Query("SELECT * FROM profile")
    abstract fun observeProfile(): Flow<Profile?>

    @Upsert
    abstract suspend fun save(profile: Profile)

    /** A low but not freak reading: a tenth of readings are below it. Null without readings. */
    @Query(
        "SELECT value FROM reading WHERE metric = :metric AND at >= :since AND at < :until ORDER BY value LIMIT 1 " +
            "OFFSET (SELECT COUNT(*) / 10 FROM reading WHERE metric = :metric AND at >= :since AND at < :until)",
    )
    abstract suspend fun lowest(
        metric: Metric,
        since: Long,
        until: Long,
    ): Int?

    @Query("SELECT * FROM ring WHERE id = :id")
    abstract suspend fun ring(id: Long): Ring

    @Query("SELECT * FROM reading WHERE NOT isUploaded ORDER BY at LIMIT :limit")
    abstract suspend fun waitingForUpload(limit: Int): List<Reading>

    @Query("SELECT COUNT(*) FROM reading WHERE NOT isUploaded")
    abstract fun observeWaitingForUpload(): Flow<Int>

    @Query(
        "UPDATE reading SET isUploaded = 1 WHERE metric = :metric AND at = :at AND ring = :ring AND value = :value",
    )
    protected abstract suspend fun markUploaded(
        ring: Long,
        metric: Metric,
        at: Long,
        value: Int,
    )

    /** Skips any that changed since they were sent. */
    @Transaction
    open suspend fun markUploaded(readings: List<Reading>) = readings.forEach { markUploaded(it.ring, it.metric, it.at, it.value) }

    @Query("SELECT * FROM reading WHERE NOT isInHealth AND metric IN (:metrics) ORDER BY at LIMIT :limit")
    abstract suspend fun waitingForHealth(
        metrics: Set<Metric>,
        limit: Int,
    ): List<Reading>

    @Query("SELECT COUNT(*) FROM reading WHERE NOT isInHealth AND metric IN (:metrics)")
    abstract fun observeWaitingForHealth(metrics: Set<Metric>): Flow<Int>

    @Query(
        "UPDATE reading SET isInHealth = 1 WHERE metric = :metric AND at = :at AND ring = :ring AND value = :value",
    )
    protected abstract suspend fun markInHealth(
        ring: Long,
        metric: Metric,
        at: Long,
        value: Int,
    )

    @Transaction
    open suspend fun markInHealth(readings: List<Reading>) = readings.forEach { markInHealth(it.ring, it.metric, it.at, it.value) }

    @Query("UPDATE reading SET isInHealth = 0")
    protected abstract suspend fun queueReadingsForHealth()

    @Query("UPDATE recording SET isInHealth = 0")
    protected abstract suspend fun queueExerciseForHealth()

    @Transaction
    open suspend fun queueEverythingForHealth() {
        queueReadingsForHealth()
        queueExerciseForHealth()
    }

    /** For a newly connected Home Assistant, which has nothing yet. */
    @Query("UPDATE reading SET isUploaded = 0")
    abstract suspend fun queueEverything()

    @Query("SELECT * FROM ring WHERE id = :id")
    protected abstract suspend fun find(id: Long): Ring?

    @Query("DELETE FROM reading WHERE ring = :ring")
    protected abstract suspend fun deleteReadings(ring: Long)

    @Delete
    protected abstract suspend fun delete(ring: Ring)

    @Query("UPDATE ring SET finish = :finish WHERE id = :id")
    abstract suspend fun setFinish(
        id: Long,
        finish: RingFinish,
    )

    @Query("UPDATE ring SET heartRateEvery = :minutes WHERE id = :id")
    abstract suspend fun setHeartRateEvery(
        id: Long,
        minutes: Int,
    )

    @Query("UPDATE ring SET lastTriedAt = :at, lastError = :error WHERE id = :id")
    abstract suspend fun setOutcome(
        id: Long,
        at: Long,
        error: String?,
    )

    @Query("DELETE FROM recording_minute WHERE recording IN (SELECT id FROM recording WHERE ring = :ring)")
    protected abstract suspend fun deleteRecordingMinutes(ring: Long)

    @Query("DELETE FROM recording WHERE ring = :ring")
    protected abstract suspend fun deleteRecordings(ring: Long)

    @Query("DELETE FROM battery WHERE ring = :ring")
    protected abstract suspend fun deleteBattery(ring: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(level: BatteryLevel)

    @Query("SELECT * FROM battery WHERE ring = :ring ORDER BY at DESC LIMIT 1")
    protected abstract suspend fun latestBattery(ring: Long): BatteryLevel?

    suspend fun lastBattery(ring: Long): BatteryLevel? = latestBattery(ring)

    /** The ring that is paired now, in order of time. */
    @Query("SELECT battery.* FROM battery JOIN ring ON ring.id = battery.ring WHERE ring.isCurrent AND at >= :from ORDER BY at")
    abstract fun observeBattery(from: Long): Flow<List<BatteryLevel>>

    /** Once an hour is plenty while nothing changes. */
    @Transaction
    open suspend fun add(level: BatteryLevel) {
        // The person may have removed the ring while this was running.
        if (find(level.ring) == null) return
        val last = latestBattery(level.ring)
        if (last == null || last.percent != level.percent || level.at - last.at >= 3600) insert(level)
    }

    /** Forgets a ring along with everything read from it. */
    @Transaction
    open suspend fun remove(ring: Ring) {
        deleteRecordingMinutes(ring.id)
        deleteRecordings(ring.id)
        deleteReadings(ring.id)
        deleteBattery(ring.id)
        deletePauses(ring.id)
        deleteCompared(ring.id)
        delete(ring)
    }

    @Query("DELETE FROM pause WHERE ring = :ring")
    protected abstract suspend fun deletePauses(ring: Long)

    @Query("DELETE FROM compared_reading WHERE ring = :ring")
    protected abstract suspend fun deleteCompared(ring: Long)

    @Query("UPDATE ring SET isExtra = 1, since = :since WHERE address = :address AND NOT isCurrent")
    protected abstract suspend fun setExtra(
        address: String,
        since: Long,
    )

    @Query("UPDATE ring SET isExtra = 0, since = NULL WHERE id = :id")
    protected abstract suspend fun clearExtra(id: Long)

    @Query("SELECT EXISTS (SELECT 1 FROM reading WHERE ring = :ring)")
    protected abstract suspend fun hasReadings(ring: Long): Boolean

    /** Starts comparing with another ring, from [since]. */
    @Transaction
    open suspend fun addExtra(
        address: String,
        name: String,
        since: Long,
    ) {
        extraRing()?.let { removeExtra(it) }
        insert(Ring(address, name, isCurrent = false))
        setExtra(address, since)
    }

    /** Stops comparing, and forgets what was compared. */
    @Transaction
    open suspend fun removeExtra(ring: Ring) {
        deleteCompared(ring.id)
        // It may have been the current ring once.
        if (hasReadings(ring.id)) clearExtra(ring.id) else remove(ring)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun saveCompared(readings: List<ComparedReading>)

    @Transaction
    open suspend fun saveExtra(
        ring: Ring,
        readings: List<Reading>,
    ) {
        val current = find(ring.id)?.takeIf { it.isExtra } ?: return
        saveCompared(readings.map { ComparedReading(ring.id, it.metric, it.at, it.value) })
        update(ring.keeping(current))
    }

    @Query("UPDATE ring SET isCurrent = (address = :address)")
    protected abstract suspend fun setCurrent(address: String)

    @Transaction
    open suspend fun pair(
        address: String,
        name: String,
    ) {
        extraRing()?.takeIf { it.address == address }?.let { removeExtra(it) }
        insert(Ring(address, name))
        setCurrent(address)
    }

    @Transaction
    open suspend fun save(
        ring: Ring,
        readings: List<Reading>,
    ) {
        // The person may have removed the ring while this was running.
        val current = find(ring.id) ?: return
        save(readings)
        // Or paired another ring, or changed its settings.
        update(ring.keeping(current))
    }

    private fun Ring.keeping(current: Ring) =
        copy(
            isCurrent = current.isCurrent,
            finish = current.finish,
            heartRateEvery = current.heartRateEvery,
            isExtra = current.isExtra,
            since = current.since,
        )
}

@Database(
    entities = [
        Reading::class,
        Ring::class,
        Profile::class,
        Recording::class,
        RecordingMinute::class,
        BatteryLevel::class,
        ComparedReading::class,
        Pause::class,
        CheckIn::class,
    ],
    version = 13,
)
@TypeConverters(Converters::class)
abstract class WearableDatabase : RoomDatabase() {
    abstract fun dao(): WearableDao

    abstract fun recordings(): RecordingDao

    companion object {
        fun open(context: Context): WearableDatabase =
            Room
                .databaseBuilder(context, WearableDatabase::class.java, "wearable.db")
                .addMigrations(
                    NUMERIC_KEYS,
                    UPLOAD_QUEUE,
                    PROFILE,
                    FINISH,
                    SYNC_OUTCOME,
                    HEALTH_QUEUE,
                    RECORDINGS,
                    EXERCISE_IN_HEALTH,
                    BATTERY,
                    HEART_RATE_SETTING,
                    TWO_RINGS,
                    CHECK_IN,
                ).build()

        private val CHECK_IN =
            object : Migration(12, 13) {
                override fun migrate(db: SupportSQLiteDatabase) =
                    db.execSQL(
                        "CREATE TABLE check_in (day INTEGER NOT NULL, at INTEGER NOT NULL, refreshing INTEGER NOT NULL, " +
                            "energy INTEGER NOT NULL, calm INTEGER NOT NULL, comfort INTEGER NOT NULL, capable INTEGER NOT NULL, " +
                            "tags TEXT NOT NULL, readiness INTEGER, sleep INTEGER, activity INTEGER, PRIMARY KEY(day))",
                    )
            }

        private val TWO_RINGS =
            object : Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE ring ADD COLUMN isExtra INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE ring ADD COLUMN since INTEGER")
                    db.execSQL(
                        "CREATE TABLE compared_reading (ring INTEGER NOT NULL, metric INTEGER NOT NULL, at INTEGER NOT NULL, " +
                            "value INTEGER NOT NULL, PRIMARY KEY(metric, at, ring))",
                    )
                    db.execSQL(
                        "CREATE TABLE pause (ring INTEGER NOT NULL, startedAt INTEGER NOT NULL, endedAt INTEGER, " +
                            "PRIMARY KEY(ring, startedAt))",
                    )
                }
            }

        private val HEART_RATE_SETTING =
            object : Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE ring ADD COLUMN heartRateEvery INTEGER NOT NULL DEFAULT 6")
                    db.execSQL("ALTER TABLE ring ADD COLUMN heartRateSetTo INTEGER")
                    db.execSQL("ALTER TABLE ring ADD COLUMN heartRateSetAt INTEGER")
                }
            }

        private val BATTERY =
            object : Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) =
                    db.execSQL(
                        "CREATE TABLE battery (ring INTEGER NOT NULL, at INTEGER NOT NULL, percent INTEGER NOT NULL, " +
                            "PRIMARY KEY(ring, at))",
                    )
            }

        private val EXERCISE_IN_HEALTH =
            object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) =
                    db.execSQL("ALTER TABLE recording ADD COLUMN isInHealth INTEGER NOT NULL DEFAULT 0")
            }

        private val RECORDINGS =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE recording (ring INTEGER NOT NULL, kind TEXT NOT NULL, startedAt INTEGER NOT NULL, " +
                            "plannedUntil INTEGER NOT NULL, oxygenEvery INTEGER NOT NULL, endedAt INTEGER, activity TEXT, " +
                            "batteryAtStart INTEGER, batteryAtEnd INTEGER, drops INTEGER NOT NULL, missedOxygen INTEGER NOT NULL, " +
                            "note TEXT NOT NULL, isMerged INTEGER NOT NULL, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)",
                    )
                    db.execSQL(
                        "CREATE TABLE recording_minute (recording INTEGER NOT NULL, metric INTEGER NOT NULL, " +
                            "minute INTEGER NOT NULL, `values` BLOB NOT NULL, PRIMARY KEY(recording, metric, minute))",
                    )
                }
            }

        private val HEALTH_QUEUE =
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) =
                    db.execSQL("ALTER TABLE reading ADD COLUMN isInHealth INTEGER NOT NULL DEFAULT 0")
            }

        private val SYNC_OUTCOME =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE ring ADD COLUMN lastTriedAt INTEGER")
                    db.execSQL("ALTER TABLE ring ADD COLUMN lastError TEXT")
                }
            }

        private val FINISH =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE ring ADD COLUMN finish TEXT")
            }

        private val PROFILE =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) =
                    db.execSQL(
                        "CREATE TABLE profile (birthYear INTEGER NOT NULL, heightCm INTEGER NOT NULL, " +
                            "weightKg INTEGER NOT NULL, sex TEXT NOT NULL, unit TEXT NOT NULL, " +
                            "id INTEGER NOT NULL, PRIMARY KEY(id))",
                    )
            }

        private val UPLOAD_QUEUE =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) =
                    db.execSQL("ALTER TABLE reading ADD COLUMN isUploaded INTEGER NOT NULL DEFAULT 0")
            }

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
