package io.github.seanlmccullough.localwearable.ble

import kotlin.test.Test
import kotlin.test.assertEquals

class NearbyRingsTest {
    private val rings = NearbyRings()

    private fun order(now: Long) = rings.closestFirst(now).map { it.address }

    @Test
    fun `two rings with the same name are told apart by distance`() {
        rings.add("A", "Anko1", -60, 0)
        rings.add("B", "Anko1", -80, 0)
        assertEquals(listOf("A", "B"), order(0))
        repeat(5) {
            rings.add("A", "Anko1", -75, it * 500L)
            rings.add("B", "Anko1", -38, it * 500L)
        }
        assertEquals(
            listOf(NearbyRing("B", "Anko1", Closeness.TOUCHING), NearbyRing("A", "Anko1", Closeness.FAR)),
            rings.closestFirst(2000),
        )
    }

    @Test
    fun `one stray reading does not reorder the list`() {
        repeat(5) {
            rings.add("A", "Anko1", -45, it * 500L)
            rings.add("B", "Anko1", -70, it * 500L)
        }
        rings.add("B", "Anko1", -40, 2500)
        assertEquals(listOf("A", "B"), order(2500))
    }

    @Test
    fun `rings that go quiet drop off`() {
        rings.add("A", "Anko1", -45, 0)
        rings.add("B", "Anko1", -60, 15_000)
        assertEquals(listOf("B"), order(21_000))
    }
}
