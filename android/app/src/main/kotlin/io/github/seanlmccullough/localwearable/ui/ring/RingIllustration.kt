package io.github.seanlmccullough.localwearable.ui.ring

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * A drawing of the ring on a transparent background. Decorative, so it has no description.
 *
 * It is worked out from the ring's shape and not from any picture, so it can be freely licensed.
 */
@Composable
fun RingIllustration(
    finish: RingFinish,
    ringSize: RingSize,
    pose: RingPose,
    boxSize: Dp,
    modifier: Modifier = Modifier,
) {
    RingIllustration(finish, ringSize, { pose.orientation }, boxSize, modifier)
}

/** @param orientation read while drawing, so a moving ring redraws without recomposing */
@Composable
internal fun RingIllustration(
    finish: RingFinish,
    ringSize: RingSize,
    orientation: () -> RingOrientation,
    boxSize: Dp,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier.size(boxSize).drawWithCache {
            val parts = ringParts(size, finish, ringSize, orientation())
            onDrawBehind { draw(parts) }
        },
    )
}

private val RingPose.orientation: RingOrientation
    get() =
        when (this) {
            RingPose.STANDING -> RingOrientation.STANDING
            RingPose.LYING -> RingOrientation.LYING
        }

/** Still rings sit in the middle of their [area]. A falling one sinks towards the table. */
internal fun ringCentre(
    area: Offset,
    orientation: RingOrientation,
    ringSize: RingSize,
    scale: Float,
): Offset {
    if (orientation == RingOrientation.LYING) return area
    val sunk = (ringSize.radius - HALF_WIDTH) * (1 - sin(orientation.lean))
    return area - Offset(0f, orientation.risePerHeight * sunk * scale * 0.4f)
}

/** Half the width of the band. Lengths are relative to the medium ring's outer radius. */
private const val HALF_WIDTH = 0.33f

/** Draws the ring filling the current drawing area. */
fun DrawScope.drawRing(
    finish: RingFinish,
    ringSize: RingSize,
    pose: RingPose,
) = draw(ringParts(size, finish, ringSize, pose.orientation))

private fun ringParts(
    area: Size,
    finish: RingFinish,
    ringSize: RingSize,
    orientation: RingOrientation,
): Parts {
    // Scaled for the largest ring, so that sizes compare.
    val scale = area.minDimension / (2 * RingSize.LARGE.radius + 0.1f)
    return RingDrawing(
        RingGeometry(orientation, ringCentre(area.center, orientation, ringSize, scale), scale),
        finish,
        ringSize,
    ).parts(scale)
}

private fun DrawScope.draw(parts: Parts) {
    parts.body.forEach { drawPath(it.path, it.brush) }
    clipPath(parts.wall) { parts.inside.forEach { drawPath(it.path, it.brush) } }
    clipPath(parts.hole) { drawPath(parts.farEdge, Color.White.copy(alpha = 0.25f), style = Stroke(0.02f * parts.scale)) }
    drawPath(parts.hole, Color.White.copy(alpha = 0.28f), style = Stroke(0.012f * parts.scale))
}

private class Part(
    val path: Path,
    val brush: Brush,
)

private class Parts(
    val scale: Float,
    val body: List<Part>,
    /** Everything seen through the near opening. */
    val hole: Path,
    val farEdge: Path,
    /** The part of [hole] that isn't see-through. */
    val wall: Path,
    val inside: List<Part>,
)

/** Lengths are relative to the medium ring's outer radius. */
private class RingDrawing(
    private val geometry: RingGeometry,
    private val finish: RingFinish,
    ringSize: RingSize,
) {
    private val outer = ringSize.radius
    private val rim = outer - 0.075f
    private val lining = outer - 0.11f
    private val inner = outer - 0.17f

    fun parts(scale: Float): Parts {
        val hole = path(geometry.circle(inner, HALF_WIDTH))
        val farEdge = path(geometry.circle(inner, -HALF_WIDTH))
        val band =
            hull(
                geometry.circle(outer - 0.05f, -HALF_WIDTH) +
                    geometry.circle(outer, -HALF_WIDTH + BEVEL / 2) +
                    geometry.circle(outer, HALF_WIDTH - BEVEL),
            )
        val bevel = hull(geometry.circle(outer, HALF_WIDTH - BEVEL) + geometry.circle(rim, HALF_WIDTH))
        val wall = hole - farEdge
        return Parts(
            scale = scale,
            body =
                listOf(
                    Part(path(band) - hole, shaded(isInside = false) { metal(it, tilt = 0f, gloss = 14) }),
                    Part(path(bevel) - hole, shaded(isInside = false) { metal(it, tilt = 0.9f, gloss = 30) }),
                    Part(path(geometry.circle(rim, HALF_WIDTH)) - hole, SolidColor(tone(0.8f))),
                    Part(path(geometry.circle(lining, HALF_WIDTH)) - hole, SolidColor(Color(0xFF22252C))),
                ),
            hole = hole,
            farEdge = farEdge,
            wall = wall,
            inside = listOf(Part(wall, shaded(isInside = true, ::glass))) + electronics(),
        )
    }

    /** A charging contact and a simplified sensor board, laid out along the wall we can see. */
    private fun electronics(): List<Part> =
        listOf(
            disc(0.80f, 0f, 0.150f, 0xFF0B0C10),
            disc(0.80f, 0f, 0.130f, 0xFFE9EBEF),
            disc(0.80f, 0f, 0.072f, 0xFF15171C),
            disc(0.80f, 0f, 0.034f, 0xFFF5F6F8),
            patch(0.30f, 0.02f, 0.15f, 0.115f, 0xFF2F3440),
            patch(0.30f, 0.02f, 0.12f, 0.090f, 0xFF3B4150),
            patch(0.06f, -0.12f, 0.028f, 0.034f, GOLD),
            patch(0.06f, 0f, 0.028f, 0.034f, GOLD),
            patch(0.06f, 0.12f, 0.028f, 0.034f, GOLD),
            patch(-0.16f, 0.07f, 0.055f, 0.050f, 0xFFCFD3DA),
            patch(-0.16f, -0.08f, 0.055f, 0.035f, 0xFF8D93A0),
            patch(-0.44f, 0f, 0.095f, 0.100f, 0xFFC98B4B),
            patch(-0.44f, 0f, 0.055f, 0.058f, 0xFF7DE0A4),
            disc(-0.70f, 0.10f, 0.022f, GOLD),
            disc(-0.70f, -0.08f, 0.022f, GOLD),
        )

    private fun disc(
        angle: Float,
        along: Float,
        radius: Float,
        color: Long,
    ) = onWall(color) { i, count ->
        val turn = RingGeometry.FULL_TURN * i / count
        geometry.wallPoint(inner, angle + radius * cos(turn) / inner, along + radius * sin(turn))
    }

    /** A rectangle that follows the curve of the wall. */
    private fun patch(
        angle: Float,
        along: Float,
        halfAngle: Float,
        halfLength: Float,
        color: Long,
    ) = onWall(color) { i, count ->
        val side = count / 2
        val step = i % side / (side - 1f) * 2 - 1
        val direction = if (i < side) 1 else -1
        geometry.wallPoint(inner, angle + halfAngle * step * direction, along - halfLength * direction)
    }

    private fun onWall(
        color: Long,
        point: (i: Int, count: Int) -> Offset,
    ) = Part(path(List(OUTLINE_POINTS) { point(it, OUTLINE_POINTS) }), SolidColor(Color(color)))

    private fun shaded(
        isInside: Boolean,
        color: (surface: Vector) -> Color,
    ): Brush {
        val angles = geometry.visibleAngles(isInside)
        val start = angles.firstOrNull()?.let(geometry::acrossScreen) ?: 0f
        val end = angles.lastOrNull()?.let(geometry::acrossScreen) ?: 0f
        // Seen straight on, this surface is edge-on and has no width to shade.
        if (end - start < 0.01f) return SolidColor(color(geometry.outwards(0f)))
        val stops =
            angles.map { angle ->
                val surface = geometry.outwards(angle) * (if (isInside) -1f else 1f)
                (geometry.acrossScreen(angle) - start) / (end - start) to color(surface)
            }
        val radius = if (isInside) inner else outer
        return Brush.linearGradient(
            *stops.toTypedArray(),
            start = geometry.onCrossing(start * radius),
            end = geometry.onCrossing(end * radius),
        )
    }

    /** @param tilt how far the surface leans towards the opening */
    private fun metal(
        surface: Vector,
        tilt: Float,
        gloss: Int,
    ): Color {
        val normal = (surface + geometry.axis * tilt).normalised()
        val direct = (normal dot LIGHT).coerceAtLeast(0f)
        val shine = (normal dot HALFWAY).coerceAtLeast(0f).pow(gloss)
        val edge = (1 - normal.z.coerceAtLeast(0f)).pow(3)
        return tone(0.12f + 0.5f * direct + 0.5f * shine + 0.25f * edge)
    }

    private fun glass(surface: Vector): Color {
        val direct = (surface dot LIGHT).coerceAtLeast(0f).pow(2)
        return lerp(Color(0xFF12141A), Color(0xFF464B58), (direct + 0.15f * surface.z).coerceIn(0f, 1f))
    }

    private fun tone(brightness: Float): Color {
        val (dark, middle, light) =
            when (finish) {
                RingFinish.SILVER -> Triple(Color(0xFF8E939C), Color(0xFFD3D7DE), Color.White)
                RingFinish.BLACK -> Triple(Color(0xFF1B1B1F), Color(0xFF4B494C), Color(0xFFA5A09E))
                RingFinish.ROSE_GOLD -> Triple(Color(0xFFB07A62), Color(0xFFE4B39B), Color(0xFFFFE8DC))
            }
        val level = brightness.coerceIn(0f, 1f)
        return if (level < 0.5f) lerp(dark, middle, level * 2) else lerp(middle, light, level * 2 - 1)
    }

    private fun path(points: List<Offset>) =
        Path().apply {
            points.forEachIndexed { i, point -> if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
            close()
        }

    private operator fun Path.minus(other: Path) = Path.combine(PathOperation.Difference, this, other)

    private companion object {
        const val BEVEL = 0.1f
        const val GOLD = 0xFFD9B27A
        const val OUTLINE_POINTS = 24
        val LIGHT = Vector(-0.45f, -0.75f, 0.5f).normalised()

        /** Between the light and the viewer, where reflections peak. */
        val HALFWAY = (LIGHT + Vector(0f, 0f, 1f)).normalised()
    }
}

@Preview(showBackground = true)
@Composable
private fun RingPreview() = RingIllustration(RingFinish.SILVER, RingSize.MEDIUM, RingPose.STANDING, 160.dp)
