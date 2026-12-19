package io.github.seanlmccullough.localwearable.data

import androidx.room.Entity
import java.time.Duration

/** How full a ring was at a sync. [at] is UTC epoch seconds. */
@Entity(tableName = "battery", primaryKeys = ["ring", "at"])
data class BatteryLevel(
    /** [Ring.id] */
    val ring: Long,
    val at: Long,
    val percent: Int,
)

/** When to charge, with some left in case the wearer forgets. */
const val BATTERY_LOW = 20

private const val FULL = 100
private const val SMALLEST_DROP = 10
private val SHORTEST_USE = Duration.ofHours(24).seconds

/** Longer than this between syncs, and a charge could have gone unnoticed. */
private val LONGEST_UNSEEN = Duration.ofHours(12).seconds

/**
 * How long until the newest of [levels] falls to [BATTERY_LOW], going by how fast it fell before. Null
 * until there is enough to go by. Expects them in order of time.
 *
 * Leaves out time at 100%, because the ring says that for hours after it starts to run down, and time
 * when the level rose, because the ring was charging.
 */
fun batteryLasts(levels: List<BatteryLevel>): Duration? {
    val left = (levels.lastOrNull()?.percent ?: return null) - BATTERY_LOW
    var drop = 0
    var seconds = 0L
    for ((before, after) in levels.zipWithNext()) {
        val isRunningDown = before.percent < FULL && after.percent <= before.percent
        if (!isRunningDown || after.at - before.at > LONGEST_UNSEEN) continue
        drop += before.percent - after.percent
        seconds += after.at - before.at
    }
    if (drop < SMALLEST_DROP || seconds < SHORTEST_USE) return null
    return Duration.ofSeconds(left.coerceAtLeast(0) * seconds / drop)
}
