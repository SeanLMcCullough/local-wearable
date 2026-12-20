package io.github.seanlmccullough.localwearable.ble

import kotlin.test.Test
import kotlin.test.assertEquals

class NearbyRingsTest {
    private val rings = NearbyRings()

    private fun add(
        address: String,
        rssi: Int,
        at: Long,
    ) = rings.add(address, "Anko1", isRing = true, rssi, at)

    private fun closeness(now: Long) = rings.inOrder(now).associate { it.address to it.closeness }

    @Test
    fun `two rings with the same name are told apart by distance`() {
        add("A", -60, 0)
        add("B", -80, 0)
        repeat(5) {
            add("A", -75, it * 500L)
            add("B", -38, it * 500L)
        }
        assertEquals(mapOf("A" to Closeness.FAR, "B" to Closeness.TOUCHING), closeness(2000))
    }

    @Test
    fun `nothing ever moves, whatever the signals do`() {
        for (address in listOf("C", "A", "B")) add(address, -60, 0)
        repeat(50) { for (address in listOf("B", "C", "A")) add(address, -90 + it * 37 % 60, it * 500L) }
        assertEquals(listOf("C", "A", "B"), rings.inOrder(25_000).map { it.address })
        assertEquals(listOf("C", "A", "B"), rings.inOrder(900_000).map { it.address })
    }

    @Test
    fun `one stray reading does not make a ring look close`() {
        repeat(5) { add("A", -70, it * 500L) }
        add("A", -40, 2500)
        assertEquals(Closeness.NEAR, closeness(2500)["A"])
    }

    @Test
    fun `rings that go quiet say so, and come back`() {
        add("A", -45, 0)
        assertEquals(Closeness.GONE, closeness(21_000)["A"])
        add("A", -60, 22_000)
        assertEquals(Closeness.NEAR, closeness(22_000)["A"])
    }
}
