package io.github.seanlmccullough.localwearable.data

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BatteryTest {
    private fun levels(vararg hourly: Int) = hourly.mapIndexed { hour, percent -> BatteryLevel(1, hour * 3600L, percent) }

    /** Falls by one every two hours. */
    private fun falling(
        from: Int,
        hours: Int,
    ) = IntArray(hours) { from - it / 2 }

    @Test
    fun `goes by how fast it fell`() {
        // 90 down to 70 in 40 hours leaves 50 to go, at 2 hours each.
        assertEquals(Duration.ofHours(100), batteryLasts(levels(*falling(90, 41))))
    }

    @Test
    fun `ignores sitting at full, and charging`() {
        val full = IntArray(20) { 100 }
        val twice = falling(90, 41) + intArrayOf(85, 100) + full + falling(90, 41)
        assertEquals(Duration.ofHours(100), batteryLasts(levels(*full, *twice)))
    }

    @Test
    fun `ignores gaps that could hide a charge`() {
        val before = levels(*falling(90, 41))
        val after = before.map { it.copy(at = it.at + Duration.ofDays(9).seconds, percent = it.percent - 20) }
        assertEquals(Duration.ofHours(60), batteryLasts(before + after))
    }

    @Test
    fun `says nothing from too little`() {
        assertNull(batteryLasts(emptyList()))
        assertNull(batteryLasts(levels(*IntArray(100) { 100 })))
        assertNull(batteryLasts(levels(*falling(90, 12))))
        assertNull(batteryLasts(levels(95, 80, 60)))
    }

    @Test
    fun `never less than nothing`() {
        assertEquals(Duration.ZERO, batteryLasts(levels(*falling(35, 41))))
    }
}
