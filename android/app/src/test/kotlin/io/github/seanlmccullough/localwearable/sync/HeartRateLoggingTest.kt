package io.github.seanlmccullough.localwearable.sync

import java.time.Instant
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeartRateLoggingTest {
    private fun starts(vararg minutesApart: Int) =
        minutesApart.runningFold(Instant.parse("2026-01-02T00:00:00Z")) { at, gap -> at.plusSeconds(gap * 60L) }

    @Test
    fun `the recommended pace is the fastest that lasts all day`() {
        assertNull(heartRateEnds(RECOMMENDED_HEART_RATE))
        assertEquals(LocalTime.of(21, 15), heartRateEnds(RECOMMENDED_HEART_RATE - 1))
        assertEquals(LocalTime.of(4, 15), heartRateEnds(1))
    }

    @Test
    fun `an uneven rhythm is still on pace`() {
        val uneven = IntArray(20) { if (it % 2 == 0) 4 else 6 }
        assertEquals(false, isOffPace(starts(*uneven), 5))
        assertEquals(true, isOffPace(starts(*uneven), 6))
    }

    @Test
    fun `time without the ring does not count`() {
        assertEquals(false, isOffPace(starts(*IntArray(12) { 6 }, 300, *IntArray(12) { 6 }), 6))
    }

    @Test
    fun `needs about an hour to judge`() {
        assertEquals(false, isOffPace(starts(*IntArray(11) { 5 }), 6))
        assertEquals(false, isOffPace(emptyList(), 6))
    }
}
