package io.github.seanlmccullough.localwearable.ui.ring

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A direction in view space: x right, y down, z towards the viewer. */
internal data class Vector(
    val x: Float,
    val y: Float,
    val z: Float,
) {
    operator fun plus(other: Vector) = Vector(x + other.x, y + other.y, z + other.z)

    operator fun times(scale: Float) = Vector(x * scale, y * scale, z * scale)

    infix fun dot(other: Vector) = x * other.x + y * other.y + z * other.z

    infix fun cross(other: Vector) = Vector(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)

    fun normalised() = this * (1 / sqrt(this dot this))
}

/**
 * A ring seen from outside, without perspective. Points on it are given by [point]: how far from
 * the centre line, the angle around it, and how far along it towards the end we look into.
 */
internal class RingGeometry(
    pose: RingPose,
    private val centre: Offset,
    private val scale: Float,
) {
    /** The centre line, pointing to the open end we look into. */
    val axis: Vector =
        when (pose) {
            RingPose.STANDING -> Vector(0.71f, 0.14f, 0.69f)
            RingPose.LYING -> Vector(0.06f, -0.88f, 0.50f)
        }.normalised()

    private val down =
        when (pose) {
            RingPose.STANDING -> Vector(0f, 1f, 0f)
            RingPose.LYING -> Vector(1f, 0f, 0f)
        }.let { (it + axis * -(it dot axis)).normalised() }

    private val across = down cross axis

    fun point(
        radius: Float,
        angle: Float,
        along: Float,
    ): Offset {
        val position = outwards(angle) * radius + axis * along
        return centre + Offset(position.x, position.y) * scale
    }

    fun outwards(angle: Float): Vector = across * cos(angle) + down * sin(angle)

    fun circle(
        radius: Float,
        along: Float,
    ): List<Offset> = List(CIRCLE_POINTS) { point(radius, FULL_TURN * it / CIRCLE_POINTS, along) }

    /** The angle at which the inside wall faces the viewer most directly. */
    val facingAngle: Float = angles().minBy { outwards(it).z }

    /**
     * Where each angle of a surface falls on screen, across the ring. A cylinder's brightness
     * depends only on this, so a plain linear gradient shades it exactly.
     */
    fun visibleAngles(isInside: Boolean): List<Float> =
        angles()
            .filter { if (isInside) outwards(it).z < 0 else outwards(it).z > 0 }
            .sortedBy { acrossScreen(it) }

    /** Unit distance across the screen, at right angles to the ring's centre line. */
    fun acrossScreen(angle: Float): Float = outwards(angle).let { it.x * crossing.x + it.y * crossing.y }

    private val crossing = Offset(-axis.y, axis.x).let { it / it.getDistance() }

    fun onCrossing(distance: Float): Offset = centre + crossing * (distance * scale)

    private fun angles() = List(SHADES) { FULL_TURN * it / SHADES }

    companion object {
        const val FULL_TURN = (2 * PI).toFloat()
        private const val CIRCLE_POINTS = 120
        private const val SHADES = 72
    }
}

/** The outline around [points], as a rubber band would make it. */
internal fun hull(points: List<Offset>): List<Offset> {
    val sorted = points.sortedWith(compareBy({ it.x }, { it.y }))

    fun half(ordered: List<Offset>): List<Offset> {
        val outline = mutableListOf<Offset>()
        for (point in ordered) {
            while (outline.size > 1 && !turnsLeft(outline[outline.size - 2], outline.last(), point)) {
                outline.removeAt(outline.lastIndex)
            }
            outline += point
        }
        return outline.dropLast(1)
    }
    return half(sorted) + half(sorted.reversed())
}

private fun turnsLeft(
    from: Offset,
    via: Offset,
    to: Offset,
) = (via.x - from.x) * (to.y - from.y) - (via.y - from.y) * (to.x - from.x) > 0
