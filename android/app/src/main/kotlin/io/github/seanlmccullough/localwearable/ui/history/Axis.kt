package io.github.seanlmccullough.localwearable.ui.history

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** A vertical axis with round-numbered ticks. */
internal data class Axis(
    val ticks: List<Int>,
) {
    /** 0 at the bottom tick, 1 at the top. */
    fun fraction(value: Int): Float = (value - ticks.first()).toFloat() / (ticks.last() - ticks.first())

    companion object {
        private const val INTERVALS = 4

        /** For amounts, where bar lengths only compare fairly from zero. */
        fun fromZero(highest: Int): Axis = covering(0, max(highest, INTERVALS))

        /** For blood oxygen: up to 100%, and down far enough to show [lowest]. */
        fun percent(lowest: Int): Axis =
            Axis(
                (
                    minOf(lowest, 85) / 5 * 5..100 step
                        if (lowest <
                            70
                        ) {
                            10
                        } else {
                            5
                        }
                ).toList().let { if (it.last() < 100) it + 100 else it },
            )

        /** For lengths of time in minutes, with ticks on whole hours. */
        fun hours(longest: Int): Axis {
            val step = ceil(longest / 60.0 / INTERVALS).toInt().coerceAtLeast(1) * 60
            return Axis((0..ceil(longest / step.toDouble()).toInt()).map { it * step })
        }

        /** For times on the clock in minutes from midnight, with ticks on even hours. */
        fun clock(
            lowest: Int,
            highest: Int,
        ): Axis {
            val step = listOf(60, 120, 180, 240, 360).first { it == 360 || highest - lowest <= it * INTERVALS }
            return Axis((floor(lowest / step.toDouble()).toInt()..ceil(highest / step.toDouble()).toInt()).map { it * step })
        }

        fun around(
            lowest: Int,
            highest: Int,
        ): Axis = covering(lowest, max(highest, lowest + 20))

        private fun covering(
            lowest: Int,
            highest: Int,
        ): Axis {
            val step = roundUp((highest - lowest) / INTERVALS.toDouble())
            val from = floor(lowest / step.toDouble()).toInt()
            val to = ceil(highest / step.toDouble()).toInt()
            return Axis((from..to).map { it * step })
        }

        /** The next 1, 2 or 5 times a power of ten. */
        private fun roundUp(value: Double): Int {
            val power = 10.0.pow(floor(log10(max(value, 1.0))))
            val multiple = listOf(1, 2, 5, 10).first { it * power >= value }
            return (multiple * power).toInt()
        }
    }
}
