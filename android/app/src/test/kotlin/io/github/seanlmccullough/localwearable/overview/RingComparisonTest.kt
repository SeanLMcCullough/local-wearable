package io.github.seanlmccullough.localwearable.overview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RingComparisonTest {
    private fun beats(
        count: Int,
        start: Long = 0,
        bpm: (Int) -> Int,
    ) = List(count) { Beat(start + it * 360L, bpm(it)) }

    @Test
    fun `rings that read at different moments are still matched`() {
        val agreement = ringAgreement(beats(20) { 60 }, beats(20, start = 120) { 64 })
        assertEquals(RingAgreement(pairs = 20, difference = 4, close = 100, typicalTogether = 62), agreement)
    }

    @Test
    fun `one ring counting beats twice does not move the middle`() {
        val agreement = checkNotNull(ringAgreement(beats(20) { if (it % 5 == 0) 120 else 60 }, beats(20) { 60 }))
        assertEquals(0, agreement.difference)
        assertEquals(80, agreement.close)
    }

    @Test
    fun `needs both rings at the same time`() {
        assertNull(ringAgreement(beats(20) { 60 }, emptyList()))
        assertNull(ringAgreement(emptyList(), beats(20) { 60 }))
        assertNull(ringAgreement(beats(20) { 60 }, beats(20, start = 100_000) { 60 }))
    }
}
