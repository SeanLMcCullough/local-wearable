package io.github.seanlmccullough.localwearable.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocationHistoryTest {
    @Test
    fun `starts off, and forgets after 90 days`() {
        assertEquals(LocationSettings(isOn = false, keepDays = 90), LocationSettings())
    }

    @Test
    fun `repeated syncs do not add points`() {
        assertTrue(LocationHistory.isDue(null, 1_000_000))
        assertFalse(LocationHistory.isDue(1_000_000 - 599, 1_000_000))
        assertTrue(LocationHistory.isDue(1_000_000 - 600, 1_000_000))
    }

    @Test
    fun `a point from the future does not block new ones`() {
        assertTrue(LocationHistory.isDue(2_000_000, 1_000_000))
    }
}
