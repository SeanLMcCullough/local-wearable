package io.github.seanlmccullough.localwearable.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.insights.Tuning
import kotlin.math.max
import kotlin.math.min

/** Parts of the dial between the band edges, in score points, leaving a gap at each edge. */
private val SEGMENTS: List<ClosedFloatingPointRange<Float>> =
    (listOf(0) + Tuning.BAND_EDGES).zip(Tuning.BAND_EDGES + 100).mapIndexed { i, (from, to) ->
        (if (i == 0) from.toFloat() else from + GAP)..(if (to == 100) 100f else to - GAP)
    }
private const val GAP = 1f

/**
 * A half-circle meter with a gap at each band edge, and the score in the middle.
 *
 * @param surface what the dial sits on, to pick a track that stays visible but never close to the fill
 */
@Composable
internal fun Dial(
    score: Int?,
    width: Dp,
    stroke: Dp,
    surface: Color,
    numberStyle: TextStyle,
    description: String,
    modifier: Modifier = Modifier,
) {
    val fill = fillFor(MaterialTheme.colorScheme.primary, LocalContentColor.current, surface)
    val track = remember(fill, surface) { trackFor(fill, surface) }
    val height = width / 2 + stroke / 2
    Box(modifier.size(width, height).semantics { contentDescription = description }, contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.size(width, height)) {
            val line = stroke.toPx()
            val diameter = size.width - line
            val topLeft = Offset(line / 2, line / 2)
            val arc = Size(diameter, diameter)

            fun draw(
                part: ClosedFloatingPointRange<Float>,
                color: Color,
            ) = drawArc(
                color,
                180f + part.start * 1.8f,
                (part.endInclusive - part.start) * 1.8f,
                false,
                topLeft,
                arc,
                style = Stroke(line, cap = StrokeCap.Butt),
            )
            for (part in SEGMENTS) draw(part, track)
            if (score != null) {
                for (part in SEGMENTS) {
                    if (score > part.start) draw(part.start..min(part.endInclusive, score.toFloat()), fill)
                }
            }
        }
        Text(score?.toString() ?: "–", style = numberStyle)
    }
}

/**
 * The accent if it stands out at least 3 to 1 on [surface], else [content], the text colour there, which
 * always does. Phones with a grey theme give an accent close to the card it sits on.
 */
internal fun fillFor(
    accent: Color,
    content: Color,
    surface: Color,
): Color = if (contrast(accent, surface) >= 3f) accent else content

/** WCAG contrast between two colours, from 1 to 21. */
internal fun contrast(
    a: Color,
    b: Color,
): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (max(x, y) + 0.05f) / (min(x, y) + 0.05f)
}

/**
 * The most visible track on [surface] that still leaves [fill] at least 3.2 to 1 against it, so the
 * filled part always reads as the score (WCAG asks 3 to 1 for parts of a graphic). Works for any
 * colours the phone picks from the wallpaper.
 */
internal fun trackFor(
    fill: Color,
    surface: Color,
): Color {
    val away = if (fill.luminance() > surface.luminance()) Color.Black else Color.White
    val candidates = (1..20).flatMap { listOf(lerp(surface, fill, it / 20f), lerp(surface, away, it / 20f)) }
    return candidates.filter { contrast(fill, it) >= 3.2f }.maxByOrNull { contrast(it, surface) } ?: surface
}

internal val SMALL_DIAL = 96.dp
internal val LARGE_DIAL = 150.dp
internal val DETAIL_DIAL = 220.dp
