package io.github.seanlmccullough.localwearable.sync

import io.github.seanlmccullough.localwearable.data.Ring
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NOW = 1_767_286_800L

class SyncStatusTest {
    private fun status(
        syncedMinutesAgo: Int?,
        error: String? = null,
        isSyncing: Boolean = false,
        nextInMinutes: Int = 5,
    ) = syncStatus(
        Ring(
            "02:00:00:00:00:01",
            "Ring",
            lastSyncedAt = syncedMinutesAgo?.let { NOW - it * 60 },
            lastTriedAt = NOW - 60,
            lastError = error,
        ),
        isSyncing,
        nextAt = NOW + nextInMinutes * 60,
        now = NOW,
    )

    @Test
    fun `one or two missed syncs are not late`() {
        assertFalse(status(syncedMinutesAgo = 16).isLate)
        assertFalse(status(syncedMinutesAgo = 46, error = "out of range").isLate)
    }

    @Test
    fun `three missed syncs are late, unless one is running now`() {
        assertTrue(status(syncedMinutesAgo = 51, error = "out of range").isLate)
        assertFalse(status(syncedMinutesAgo = 51, isSyncing = true).isLate)
    }

    @Test
    fun `a new ring is never late`() {
        val status = status(syncedMinutesAgo = null, error = "out of range")
        assertFalse(status.isLate)
        assertEquals(SyncStatus.Failure(NOW - 60, "out of range"), status.failure)
    }

    @Test
    fun `success clears the failure, and a time already past is not promised`() {
        val status = status(syncedMinutesAgo = 1, nextInMinutes = -2)
        assertNull(status.failure)
        assertNull(status.nextAt)
    }
}
