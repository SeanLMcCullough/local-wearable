package io.github.seanlmccullough.localwearable.alerts

import io.github.seanlmccullough.localwearable.data.BATTERY_LOW
import java.time.Duration

/** Stored by name, and used as the ID of Android's notification channel. */
enum class Alert {
    BATTERY_LOW,
    CHARGED,
    GOAL_MET,
    NOT_SYNCED,
}

/** What is known after a sync, whether or not it worked. Times are UTC epoch seconds. */
data class Facts(
    val now: Long,
    /** Days since 1970 in the viewer's time zone. */
    val today: Long,
    val batteryPercent: Int?,
    val steps: Int,
    val stepGoal: Int,
    val lastSyncedAt: Long?,
    /** From a short live reading when a battery alert was due, or null if none was taken or it didn't answer. */
    val isWorn: Boolean? = null,
    /** The level rose since the last sync. */
    val isCharging: Boolean = false,
)

/** Remembers what has been pointed out, so nothing is repeated. */
data class Noticed(
    val isBatteryLow: Boolean = false,
    /** Whether the battery has been below full since it was last charged. */
    val needsCharge: Boolean = false,
    val goalMetOn: Long? = null,
    /** The last sync before the silence that was pointed out. */
    val silentSince: Long? = null,
)

/** Higher than [BATTERY_LOW], so a level hovering around it doesn't repeat the alert. */
private const val NO_LONGER_LOW = 30
private const val FULL = 100
private const val WELL_BELOW_FULL = 95
private val LONG_SILENCE = Duration.ofHours(6).seconds

/** Whether [battery] would bring up a battery alert, so it is worth checking where the ring is first. */
fun isBatteryAlertDue(
    battery: Int,
    noticed: Noticed,
): Boolean = (battery <= BATTERY_LOW && !noticed.isBatteryLow) || (battery == FULL && noticed.needsCharge)

/**
 * Finds what is new in [facts]. The ring doesn't say when it is charging, so reaching a full
 * battery after being below it is taken as the end of a charge. A ring already back on a finger
 * needs no "charged" alert, and one that is charging needs no "low" alert.
 */

fun alertsFor(
    facts: Facts,
    noticed: Noticed,
): Pair<Set<Alert>, Noticed> {
    val alerts = mutableSetOf<Alert>()
    var next = noticed
    facts.batteryPercent?.let { battery ->
        // Left unnoticed while charging, so it still comes up if the charge stops short.
        if (battery <= BATTERY_LOW && !noticed.isBatteryLow && !facts.isCharging) {
            alerts += Alert.BATTERY_LOW
            next = next.copy(isBatteryLow = true)
        }
        if (battery > NO_LONGER_LOW) next = next.copy(isBatteryLow = false)
        if (battery < WELL_BELOW_FULL) next = next.copy(needsCharge = true)
        if (battery == FULL && noticed.needsCharge) {
            if (facts.isWorn != true) alerts += Alert.CHARGED
            next = next.copy(needsCharge = false)
        }
    }
    if (facts.steps >= facts.stepGoal && noticed.goalMetOn != facts.today) {
        alerts += Alert.GOAL_MET
        next = next.copy(goalMetOn = facts.today)
    }
    val lastSyncedAt = facts.lastSyncedAt
    if (lastSyncedAt != null && facts.now - lastSyncedAt > LONG_SILENCE && noticed.silentSince != lastSyncedAt) {
        alerts += Alert.NOT_SYNCED
        next = next.copy(silentSince = lastSyncedAt)
    }
    return alerts to next
}
