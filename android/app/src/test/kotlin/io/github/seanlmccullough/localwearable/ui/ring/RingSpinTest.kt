package io.github.seanlmccullough.localwearable.ui.ring

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RingSpinTest {
    @Test
    fun `lying rings are level`() {
        val geometry = RingGeometry(RingOrientation.LYING, Offset.Zero, 1f)
        val rim = geometry.circle(1f, 0.33f)
        assertEquals(0f, geometry.axis.x, 1e-6f)
        assertEquals(rim.minBy { it.x }.y, rim.maxBy { it.x }.y, 1e-3f)
    }

    @Test
    fun `spins ever faster, then lies flat and stops`() {
        val spin = RingSpin()
        var previous = 0f
        while (!spin.isDone) {
            spin.advance(1 / 60f)
            if (!spin.isDone) assertTrue(spin.turnsPerSecond >= previous - 1e-4f)
            previous = spin.turnsPerSecond
        }
        assertEquals(0f, spin.orientation.lean, 1e-3f)
        assertEquals(RingOrientation.LYING.viewedFrom, spin.orientation.viewedFrom, 1e-3f)
        assertEquals(0f, spin.turnsPerSecond)
    }

    @Test
    fun `stays inside its box and drawable from every side`() {
        val spin = RingSpin()
        val box = 100f
        val scale = box / (2 * RingSize.LARGE.radius + 0.1f)
        while (!spin.isDone) {
            spin.advance(1 / 60f)
            val geometry = RingGeometry(spin.orientation, ringCentre(Offset(50f, 50f), spin.orientation, RingSize.LARGE, scale), scale)
            assertTrue(geometry.axis.z >= 0, "always drawn from the open end facing us")
            val points = geometry.circle(RingSize.LARGE.radius, 0.33f) + geometry.circle(RingSize.LARGE.radius, -0.33f)
            assertTrue(
                points.all { it.x in -6f..106f && it.y in -6f..106f },
                "${spin.orientation} ${points.minOf { it.y }} ${points.maxOf { it.y }}",
            )
        }
    }

    @Test
    fun `sound ends quietly and never clips`() {
        val samples = ringSpinSound()
        assertTrue(samples.maxOf { abs(it.toInt()) } in 3_000..30_000)
        assertTrue(abs(samples.last().toInt()) < 100)
    }
}
