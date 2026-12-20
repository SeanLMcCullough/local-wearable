package io.github.seanlmccullough.localwearable.data

import kotlin.test.Test
import kotlin.test.assertEquals

class TwoRingsTest {
    private val readings = (0L..9L).map { Reading(1, Metric.HEART_RATE, it * 100, 60) }

    private fun kept(
        since: Long? = null,
        vararg pauses: Pause,
    ) = readings.ownReadings(since, pauses.toList()).map { it.at / 100 }

    @Test
    fun `keeps everything from a ring nobody else wore`() {
        assertEquals((0L..9L).toList(), kept())
    }

    @Test
    fun `drops what was logged while someone else had it`() {
        assertEquals(listOf(0L, 1, 2, 6, 7, 8, 9), kept(null, Pause(1, 300, 600)))
        assertEquals(listOf(0L, 1, 4), kept(null, Pause(1, 200, 400), Pause(1, 500)))
    }

    @Test
    fun `drops what was logged before it was borrowed`() {
        assertEquals(listOf(7L, 8, 9), kept(since = 700))
    }
}
