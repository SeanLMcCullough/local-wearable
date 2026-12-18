package io.github.seanlmccullough.localwearable.ui.ring

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RingTest {
    @Test
    fun `size comes from the model number`() {
        assertEquals(RingSize.SMALL, RingSize.fromName("Anko43721184"))
        assertEquals(RingSize.MEDIUM, RingSize.fromName("Anko43721191"))
        assertEquals(RingSize.LARGE, RingSize.fromName("Anko72446629"))
        assertNull(RingSize.fromName("SMART_RING"))
    }

    @Test
    fun `hull keeps corners and drops what is inside`() {
        val corners = listOf(Offset(0f, 0f), Offset(4f, 0f), Offset(4f, 4f), Offset(0f, 4f))
        assertEquals(corners.toSet(), hull(corners + Offset(2f, 2f) + Offset(1f, 3f)).toSet())
    }

    @Test
    fun `the largest ring fits its box in every pose`() {
        val box = 100f
        val scale = box / (2 * RingSize.LARGE.radius + 0.1f)
        for (pose in listOf(RingOrientation.STANDING, RingOrientation.LYING)) {
            val geometry = RingGeometry(pose, Offset(box / 2, box / 2), scale)
            for (along in listOf(-0.33f, 0.33f)) {
                assertTrue(geometry.circle(RingSize.LARGE.radius, along).all { it.x in 0f..box && it.y in 0f..box }, "$pose")
            }
        }
    }
}
