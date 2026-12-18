package io.github.seanlmccullough.localwearable.ui.ring

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A ring spun on a table, like Euler's disk: it turns on edge, starts to lean, then rolls around
 * its rim ever faster as it sinks, until it suddenly lies still.
 */
internal class RingSpin {
    var orientation = RingOrientation.STANDING
        private set

    /** Turns per second of the point that touches the table, which is what you hear. */
    var turnsPerSecond = 0f
        private set

    var seconds = 0f
        private set

    val isDone: Boolean get() = seconds >= DURATION

    /** From 0 at the start of the fall to 1 when flat. */
    private val fallen: Float get() = ((seconds - ON_EDGE) / (DURATION - ON_EDGE)).coerceIn(0f, 1f)

    fun advance(elapsed: Float) {
        seconds = min(seconds + elapsed, DURATION)
        val lean = QUARTER_TURN * (1 - fallen.pow(1.5f)).pow(0.75f)
        val spinningUp = min(seconds / SPIN_UP, 1f)
        // The flatter it lies, the faster gravity makes it roll around.
        turnsPerSecond = if (isDone) 0f else min(spinningUp * EDGE_SPEED / sqrt(sin(lean).coerceAtLeast(0.001f)), TOP_SPEED)
        val turned = (2 * PI).toFloat() * turnsPerSecond * elapsed
        val settle = fallen * fallen * (3 - 2 * fallen)
        orientation =
            RingOrientation(
                viewedFrom = RingOrientation.STANDING.viewedFrom * (1 - settle) + RingOrientation.LYING.viewedFrom * settle,
                lean = lean,
                heading = orientation.heading + turned,
                // Nearly flat, the ring itself barely turns, although its tilt races around.
                roll = orientation.roll + turned * cos(lean),
            )
    }

    companion object {
        const val DURATION = 9f
        private const val ON_EDGE = 1.6f
        private const val SPIN_UP = 0.5f
        private const val EDGE_SPEED = 1.5f
        private const val TOP_SPEED = 9f
    }
}
