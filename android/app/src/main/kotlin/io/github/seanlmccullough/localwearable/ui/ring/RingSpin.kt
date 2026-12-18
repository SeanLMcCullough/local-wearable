package io.github.seanlmccullough.localwearable.ui.ring

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cbrt
import kotlin.math.sqrt

/**
 * A ring spun on a table, like a coin or Euler's disk. Everything is an exact function of time, so
 * the picture and the sound agree however each of them is sampled.
 *
 * Once it leans, the ring rolls on its rim with its centre at rest. It then turns about the line
 * from its centre to the point touching the table, and not at all about its own centre line. For a
 * thin hoop of radius a, leaning so that its centre line is α from vertical, gravity's torque has
 * to match the turning of its angular momentum, which gives the rate of that rolling:
 *
 *     Ω² sin α = 2g / a
 *
 * Its energy is then (3/2) m g a sin α. Rolling friction removes it at a rate proportional to Ω,
 * which is what experiments with real disks find, and solving that gives
 *
 *     sin α = (1 - t/T)^(2/3)    and    Ω = Ω₁ (1 - t/T)^(-1/3)
 *
 * So it sinks ever faster, and its rate grows without limit as t reaches T: the final zip. T grows
 * with weight relative to friction. This one behaves like something far bigger and heavier than
 * a real ring, which would whirl too fast to see and be over in a couple of seconds.
 */
internal object RingSpin {
    /** Being set spinning, upright on its edge. */
    private const val FLICK = 1.8

    /** T above: how long it takes to lie down. */
    private const val FALL = 34.0

    /** Ω₁ above, in turns per second: the rate at which it starts to lean. */
    private const val EDGE_RATE = 1.9

    const val DURATION = FLICK + FALL

    private const val FULL_TURN = 2 * PI

    class Moment(
        /** sin α: 1 on edge, 0 flat. */
        val sineOfLean: Double,
        /** How many times the point touching the table has gone round, which is what you hear. */
        val turns: Double,
        val turnsPerSecond: Double,
        /** Turns of the ring about its own centre line, relative to the way it leans. */
        val rolledTurns: Double,
    )

    fun at(seconds: Double): Moment {
        if (seconds < FLICK) {
            // Speeds up smoothly from rest to the edge rate.
            val part = (seconds / FLICK).coerceAtLeast(0.0)
            val rate = EDGE_RATE * part * part * (3 - 2 * part)
            return Moment(1.0, EDGE_RATE * FLICK * part * part * part * (1 - part / 2), rate, 0.0)
        }
        val left = (1 - (seconds - FLICK) / FALL).coerceIn(0.0, 1.0)
        val sine = cbrt(left * left)
        // The integrals over time of Ω and of Ω cos α.
        val turns = EDGE_RATE * FLICK / 2 + 1.5 * EDGE_RATE * FALL * (1 - sine)
        val rolled = 1.5 * EDGE_RATE * FALL * (PI / 4 - (sine * sqrt(1 - sine * sine) + asin(sine)) / 2)
        val rate = if (left > 0) EDGE_RATE / cbrt(left) else 0.0
        return Moment(sine, turns, rate, rolled)
    }

    fun orientationAt(seconds: Double): RingOrientation {
        val moment = at(seconds)
        val start = RingOrientation.STANDING
        val end = RingOrientation.LYING
        // The viewer moves a little higher as the ring goes down, to keep looking into it.
        val sunk = (1 - moment.sineOfLean).toFloat()
        return RingOrientation(
            viewedFrom = start.viewedFrom + (end.viewedFrom - start.viewedFrom) * sunk * sunk * (3 - 2 * sunk),
            lean = asin(moment.sineOfLean).toFloat(),
            // Whole turns don't change the picture, and leaving them out keeps the numbers precise.
            heading = start.heading + (moment.turns % 1 * FULL_TURN).toFloat(),
            roll = start.roll - (moment.rolledTurns % 1 * FULL_TURN).toFloat(),
        )
    }
}
