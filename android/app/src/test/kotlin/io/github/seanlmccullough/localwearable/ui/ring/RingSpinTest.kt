package io.github.seanlmccullough.localwearable.ui.ring

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RingSpinTest {
    private val rolling = generateSequence(2.5) { it + 0.37 }.takeWhile { it < RingSpin.DURATION - 0.05 }

    private fun slope(
        seconds: Double,
        value: (RingSpin.Moment) -> Double,
    ) = (value(RingSpin.at(seconds + 1e-5)) - value(RingSpin.at(seconds - 1e-5))) / 2e-5

    @Test
    fun `lying rings are level`() {
        val geometry = RingGeometry(RingOrientation.LYING, Offset.Zero, 1f)
        val rim = geometry.circle(1f, 0.33f)
        assertEquals(0f, geometry.axis.x, 1e-6f)
        assertEquals(rim.minBy { it.x }.y, rim.maxBy { it.x }.y, 1e-3f)
    }

    @Test
    fun `gravity balances the rolling, so the rate squared times the sine of the lean stays the same`() {
        val expected = RingSpin.at(2.5).let { it.turnsPerSecond * it.turnsPerSecond * it.sineOfLean }
        for (t in rolling) {
            val moment = RingSpin.at(t)
            assertEquals(expected, moment.turnsPerSecond * moment.turnsPerSecond * moment.sineOfLean, 1e-9)
        }
    }

    @Test
    fun `friction takes energy in proportion to the rate`() {
        val expected = slope(2.5) { it.sineOfLean } / RingSpin.at(2.5).turnsPerSecond
        for (t in rolling) assertEquals(expected, slope(t) { it.sineOfLean } / RingSpin.at(t).turnsPerSecond, abs(expected) * 1e-3)
    }

    @Test
    fun `positions really are the sum of the rates`() {
        for (t in rolling + listOf(0.4, 1.1)) {
            val moment = RingSpin.at(t)
            assertEquals(moment.turnsPerSecond, slope(t) { it.turns }, moment.turnsPerSecond * 1e-3)
            val cosine = sqrt(1 - moment.sineOfLean * moment.sineOfLean)
            assertEquals(moment.turnsPerSecond * cosine, slope(t) { it.rolledTurns }, 2e-3 * moment.turnsPerSecond)
        }
    }

    @Test
    fun `it rolls without slipping, so never turns about its own centre line`() {
        // Measured from the picture itself: follow one mark on the ring and see which way it goes.
        fun mark(seconds: Double) =
            RingSpin.orientationAt(seconds).copy(viewedFrom = 0.4f).let {
                val down = it.axis cross it.across
                Triple(it.across * cos(it.roll) + down * sin(it.roll), it.axis, seconds)
            }
        for (t in rolling) {
            val step = 2e-3
            val (before, axis) = mark(t)
            val (after) = mark(t + step)
            val aboutAxis = ((after + before * -1f) dot (axis cross before)) / step
            val rate = 2 * PI * RingSpin.at(t).turnsPerSecond
            assertEquals(0.0, aboutAxis / rate, 0.05, "at $t s")
        }
    }

    @Test
    fun `builds slowly, then ends in a zip, flat and still`() {
        fun rate(left: Double) = RingSpin.at(RingSpin.DURATION - left).turnsPerSecond
        assertTrue(RingSpin.DURATION > 30)
        assertTrue(rate(17.0) < 3, "half way down it is still slow")
        assertTrue(rate(0.001) > 10 * rate(17.0), "the end runs away")
        val end = RingSpin.orientationAt(RingSpin.DURATION)
        assertEquals(0f, end.lean, 1e-3f)
        assertEquals(RingOrientation.LYING.viewedFrom, end.viewedFrom, 1e-3f)
    }

    @Test
    fun `stays inside its box and drawable from every side`() {
        val scale = 100f / (2 * RingSize.LARGE.radius + 0.1f)
        for (frame in 0..(RingSpin.DURATION * 60).toInt()) {
            val orientation = RingSpin.orientationAt(frame / 60.0)
            val geometry = RingGeometry(orientation, ringCentre(Offset(50f, 50f), orientation, RingSize.LARGE, scale), scale)
            assertTrue(geometry.axis.z >= 0, "always drawn from the open end facing us")
            val points = geometry.circle(RingSize.LARGE.radius, 0.33f) + geometry.circle(RingSize.LARGE.radius, -0.33f)
            assertTrue(points.all { it.x in -6f..106f && it.y in -6f..106f }, "frame $frame")
        }
    }

    @Test
    fun `the sound knocks exactly when the ring comes round`() {
        val samples = ringSpinSound()
        assertTrue(samples.maxOf { abs(it.toInt()) } < Short.MAX_VALUE)
        assertTrue(samples.takeLast(50).all { abs(it.toInt()) < 400 }, "dies away")
        // The biggest rough spot passes once a turn. Look for a jump in loudness at those moments.
        for (turn in 12..30) {
            val at = generateSequence(0.0) { it + 1.0 / SAMPLE_RATE }.first { RingSpin.at(it).turns >= turn }
            val i = (at * SAMPLE_RATE).toInt()

            fun loudness(range: IntRange) = range.sumOf { abs(samples[it].toInt()) } / range.count()
            assertTrue(loudness(i..i + 160) > 2 * loudness(i - 170..i - 10), "turn $turn")
        }
    }
}
