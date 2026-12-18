package io.github.seanlmccullough.localwearable.sync

import io.github.seanlmccullough.localwearable.data.Ring

/** What to tell people about syncing. Times are UTC epoch seconds. */
data class SyncStatus(
    val isSyncing: Boolean,
    val lastSyncedAt: Long?,
    /** Set when the newest try failed. */
    val failure: Failure?,
    /** When Android plans the next background sync. Null if unknown or already due. */
    val nextAt: Long?,
    /** Long enough without a sync that something may be wrong. */
    val isLate: Boolean,
) {
    data class Failure(
        val at: Long,
        val reason: String,
    )
}

/**
 * Background syncs run every 15 minutes, but one miss is ordinary: the ring often drops a
 * connection, or is in another room. Three in a row is worth pointing out.
 */
private const val LATE_AFTER_SECONDS = 50 * 60L

fun syncStatus(
    ring: Ring,
    isSyncing: Boolean,
    nextAt: Long?,
    now: Long,
): SyncStatus {
    val lastTriedAt = ring.lastTriedAt
    val lastError = ring.lastError
    return SyncStatus(
        isSyncing = isSyncing,
        lastSyncedAt = ring.lastSyncedAt,
        failure = if (lastTriedAt != null && lastError != null) SyncStatus.Failure(lastTriedAt, lastError) else null,
        nextAt = nextAt?.takeIf { it > now },
        // A new ring that has never synced is not late, only new. Its failure is shown instead.
        isLate = !isSyncing && ring.lastSyncedAt != null && now - ring.lastSyncedAt > LATE_AFTER_SECONDS,
    )
}
