package io.github.seanlmccullough.localwearable.data

import androidx.room.Entity

/**
 * From a ring worn only to compare it. Kept away from [Reading], so it can't reach charts, averages,
 * exports, Home Assistant or Health Connect.
 */
@Entity(tableName = "compared_reading", primaryKeys = ["metric", "at", "ring"])
data class ComparedReading(
    /** [Ring.id] */
    val ring: Long,
    val metric: Metric,
    /** UTC epoch seconds. */
    val at: Long,
    val value: Int,
)

/** A time when someone else had the ring. Times are UTC epoch seconds. */
@Entity(tableName = "pause", primaryKeys = ["ring", "startedAt"])
data class Pause(
    /** [Ring.id] */
    val ring: Long,
    val startedAt: Long,
    /** Null while it lasts. */
    val endedAt: Long? = null,
)

/**
 * Leaves out what the ring logged on someone else's finger: before [since], or during [pauses]. The ring
 * keeps about a week, so this can't rely on not having synced at the time.
 */
fun List<Reading>.ownReadings(
    since: Long?,
    pauses: List<Pause>,
): List<Reading> =
    filter { reading ->
        (since == null || reading.at >= since) &&
            pauses.none { reading.at >= it.startedAt && reading.at < (it.endedAt ?: Long.MAX_VALUE) }
    }
