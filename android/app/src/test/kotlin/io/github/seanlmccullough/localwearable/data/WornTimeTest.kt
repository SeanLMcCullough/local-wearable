package io.github.seanlmccullough.localwearable.data

import kotlin.test.Test
import kotlin.test.assertEquals

class WornTimeTest {
    private fun at(vararg minutes: Int) = minutes.map { Reading(1, Metric.HEART_RATE, it * 60L, 60) }

    private fun minutes(span: TimeSpan) = span.from / 60 to span.until / 60

    @Test
    fun `joins readings up to a quarter of an hour apart`() {
        val worn = WornTime.of(at(0, 5, 20, 60, 64), emptyList())
        assertEquals(listOf(0L to 25L, 60L to 69L), worn.spans.map(::minutes))
    }

    @Test
    fun `steps show the ring was worn even without a heart rate`() {
        val worn = WornTime.of(at(0), at(10, 12))
        assertEquals(listOf(0L to 17L), worn.spans.map(::minutes))
    }

    @Test
    fun `adds up only the part asked for`() {
        val worn = WornTime.of(at(0, 5, 10, 60), emptyList())
        assertEquals(10 * 60, worn.seconds(5 * 60, 30 * 60))
        assertEquals(0, worn.seconds(20 * 60, 40 * 60))
    }

    @Test
    fun `finds the gaps, including at both ends`() {
        val worn = WornTime.of(at(60, 65, 120), emptyList())
        assertEquals(listOf(0L to 60L, 70L to 120L, 125L to 200L), worn.gaps(0, 200 * 60).map(::minutes))
        assertEquals(listOf(0L to 200L), WornTime(emptyList()).gaps(0, 200 * 60).map(::minutes))
        assertEquals(emptyList(), worn.gaps(60 * 60, 70 * 60))
    }
}
