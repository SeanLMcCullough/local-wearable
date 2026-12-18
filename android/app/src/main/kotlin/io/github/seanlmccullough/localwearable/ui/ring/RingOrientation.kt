package io.github.seanlmccullough.localwearable.ui.ring

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal const val QUARTER_TURN = (PI / 2).toFloat()

/**
 * How a ring on a table is turned, in radians.
 *
 * @param viewedFrom how far above the table the viewer looks from
 * @param lean the angle of the ring's centre line from vertical: none when lying flat, a quarter
 *   turn when standing on edge
 * @param heading which way it leans, around the vertical
 * @param roll how far the ring is turned about its own centre line
 */
internal data class RingOrientation(
    val viewedFrom: Float,
    val lean: Float,
    val heading: Float,
    val roll: Float,
) {
    private val up = Vector(0f, -cos(viewedFrom), sin(viewedFrom))
    private val towardsViewer = Vector(0f, sin(viewedFrom), cos(viewedFrom))
    private val leanDirection = Vector(1f, 0f, 0f) * cos(heading) + towardsViewer * sin(heading)

    /** The ring's centre line. */
    val axis: Vector = up * cos(lean) + leanDirection * sin(lean)

    /** Where the ring's own angles start from when [roll] is zero. */
    val across: Vector = up * -sin(lean) + leanDirection * cos(lean)

    /** The [roll] that turns a point on the inside wall to face the viewer. */
    fun rollToFaceViewer(): Float = (axis cross across).let { down -> atan2(-down.z, -across.z) }

    /** How far the ring's middle moves on screen when it is raised off the table by one unit. */
    val risePerHeight: Float get() = up.y

    companion object {
        private fun facing(
            viewedFrom: Float,
            lean: Float,
            heading: Float,
        ) = RingOrientation(viewedFrom, lean, heading, 0f).let { it.copy(roll = it.rollToFaceViewer()) }

        val STANDING = facing(viewedFrom = 0.20f, lean = QUARTER_TURN, heading = 0.78f)

        /** Exactly level. */
        val LYING = facing(viewedFrom = 0.52f, lean = 0f, heading = 0f)
    }
}
