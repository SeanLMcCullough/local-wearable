package io.github.seanlmccullough.localwearable.location

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Where the phone was. Never log or upload these. */
@Entity(tableName = "point")
data class LocationPoint(
    /** UTC epoch seconds. */
    @PrimaryKey val at: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMetres: Float,
    val altitudeMetres: Double?,
)

@Dao
interface LocationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(point: LocationPoint)

    @Query("SELECT MAX(at) FROM point")
    suspend fun latestAt(): Long?

    @Query("SELECT COUNT(*) FROM point")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM point WHERE at >= :from AND at < :until AND at > :after ORDER BY at LIMIT :limit")
    suspend fun page(
        from: Long,
        until: Long,
        after: Long,
        limit: Int,
    ): List<LocationPoint>

    @Query("DELETE FROM point WHERE at < :before")
    suspend fun deleteBefore(before: Long)
}

/** Separate from the readings, and in the folder Android leaves out of every backup. */
@Database(entities = [LocationPoint::class], version = 1)
abstract class LocationDatabase : RoomDatabase() {
    abstract fun dao(): LocationDao

    companion object {
        fun open(context: Context): LocationDatabase {
            val file = File(context.noBackupFilesDir, "location.db")
            return Room.databaseBuilder(context, LocationDatabase::class.java, file.path).build()
        }
    }
}
