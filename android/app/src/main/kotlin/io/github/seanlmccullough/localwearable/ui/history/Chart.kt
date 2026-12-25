package io.github.seanlmccullough.localwearable.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One selectable item. [x] runs from 0 to 1 across the chart. */
internal data class Mark(
    val x: Float,
    val value: Int,
    val description: String,
    /** For a range, where [value] is the typical reading. */
    val low: Int = value,
    val high: Int = value,
)

/** Single readings, and the line through them. */
internal data class SecondLine(
    val groups: List<List<Mark>>,
    val trend: List<List<Mark>>,
)

internal enum class ChartType {
    /** Joins up each group, but not one group to the next. */
    LINE,
    BARS,
    RANGES,

    /** Solid ranges without a typical value. */
    SPANS,
}

internal data class ChartLabel(
    val x: Float,
    val text: String,
)

/**
 * Tap or drag to select a mark. Its value replaces [summary], clear of the finger.
 *
 * @param shaded parts to mark as missing, from 0 to 1 across the chart
 * @param bands parts to tint, such as sleep
 * @param bars small bars at the foot of a line chart, compared only with each other
 * @param second another line on the same axis, dashed so that it doesn't depend on colour
 * @param trend the line to draw in a [ChartType.LINE] chart, which turns the marks into faint dots
 */
@Composable
internal fun ChartCard(
    title: String,
    summary: String,
    type: ChartType,
    groups: List<List<Mark>>,
    axis: Axis?,
    slots: Int,
    labels: List<ChartLabel>,
    note: String? = null,
    tickText: (Int) -> String = { "%,d".format(it) },
    trend: List<List<Mark>>? = null,
    shaded: List<ClosedFloatingPointRange<Float>> = emptyList(),
    bands: List<ClosedFloatingPointRange<Float>> = emptyList(),
    bars: List<Mark> = emptyList(),
    second: SecondLine? = null,
    footer: @Composable () -> Unit = {},
) {
    val marks = remember(groups, second) { (groups + second?.groups.orEmpty()).flatten() }
    var selected by remember(groups, second) { mutableStateOf<Mark?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(selected?.description ?: summary, style = MaterialTheme.typography.bodyLarge)
            if (axis == null || marks.isEmpty()) {
                footer()
                return@Column
            }

            val colors = MaterialTheme.colorScheme
            val surface = colors.surfaceContainerHighest
            val textStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
            val measurer = rememberTextMeasurer()

            fun Density.select(
                touch: Offset,
                width: Int,
            ) {
                val plot = plotArea(Size(width.toFloat(), 0f))
                val x = (touch.x - plot.left) / plot.width
                selected = marks.minBy { abs(it.x - x) }
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .semantics { contentDescription = "$title. $summary" }
                    .pointerInput(marks) { detectTapGestures { select(it, size.width) } }
                    .pointerInput(marks) {
                        detectDragGesturesAfterLongPress(onDragStart = { select(it, size.width) }) { change, _ ->
                            change.consume()
                            select(change.position, size.width)
                        }
                    },
            ) {
                val plot = plotArea(size)

                fun y(value: Int) = plot.bottom - axis.fraction(value) * plot.height

                fun x(mark: Mark) = plot.left + mark.x * plot.width

                for (part in shaded) {
                    val width = (part.endInclusive - part.start) * plot.width
                    drawRect(
                        colors.outlineVariant.copy(alpha = 0.35f),
                        Offset(plot.left + part.start * plot.width, plot.top),
                        Size(width, plot.height),
                    )
                }
                for (part in bands) {
                    val width = (part.endInclusive - part.start) * plot.width
                    drawRect(
                        colors.primary.copy(alpha = 0.15f),
                        Offset(plot.left + part.start * plot.width, plot.top),
                        Size(width, plot.height),
                    )
                }
                val tallest = bars.maxOfOrNull { it.value } ?: 0
                for (bar in bars.filter { it.value > 0 }) {
                    val width = plot.width / bars.size - 2.dp.toPx()
                    val top = plot.bottom - bar.value.toFloat() / tallest * plot.height / 3
                    drawBar(Rect(x(bar) - width / 2, top, x(bar) + width / 2, plot.bottom), colors.primary.copy(alpha = 0.4f))
                }
                for (tick in axis.ticks) {
                    drawLine(colors.outlineVariant, Offset(plot.left, y(tick)), Offset(plot.right, y(tick)), 1.dp.toPx())
                    val text = measurer.measure(tickText(tick), textStyle)
                    drawText(text, topLeft = Offset(plot.left - 8.dp.toPx() - text.size.width, y(tick) - text.size.height / 2f))
                }
                for (label in labels) {
                    val at = plot.left + label.x * plot.width
                    drawLine(colors.outline, Offset(at, plot.bottom), Offset(at, plot.bottom + 4.dp.toPx()), 1.dp.toPx())
                    val text = measurer.measure(label.text, textStyle)
                    val centred = at - text.size.width / 2f
                    drawText(text, topLeft = Offset(min(centred, size.width - text.size.width), plot.bottom + 7.dp.toPx()))
                }

                val slot = plot.width / slots
                when (type) {
                    ChartType.LINE -> {
                        selected?.let { drawLine(colors.outline, Offset(x(it), plot.top), Offset(x(it), plot.bottom), 1.dp.toPx()) }
                        if (second != null) {
                            for (mark in second.groups.flatten()) {
                                drawCircle(colors.tertiary.copy(alpha = 0.35f), 1.5.dp.toPx(), Offset(x(mark), y(mark.value)))
                            }
                            val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                            for (group in second.trend) drawRun(group.map { Offset(x(it), y(it.value)) }, colors.tertiary, dash)
                        }
                        if (trend != null) {
                            for (mark in groups.flatten()) {
                                drawCircle(
                                    colors.primary.copy(alpha = 0.35f),
                                    1.5.dp.toPx(),
                                    Offset(x(mark), y(mark.value)),
                                )
                            }
                        }
                        for (group in trend ?: groups) drawRun(group.map { Offset(x(it), y(it.value)) }, colors.primary)
                        selected?.let { drawDot(Offset(x(it), y(it.value)), colors.primary, surface) }
                    }

                    ChartType.BARS -> {
                        val width = min(slot - 2.dp.toPx(), 24.dp.toPx())
                        for (mark in marks) {
                            if (mark.value == 0) continue
                            val bar = Rect(x(mark) - width / 2, y(mark.value), x(mark) + width / 2, plot.bottom)
                            drawBar(bar, colors.primary.copy(alpha = fade(mark, selected)))
                        }
                    }

                    ChartType.RANGES, ChartType.SPANS -> {
                        val isRange = type == ChartType.RANGES
                        val width = min(slot - 2.dp.toPx(), (if (isRange) 12 else 24).dp.toPx())
                        for (mark in marks) {
                            // The rounded ends stay inside the range, unless it is too short to draw.
                            val height = max(y(mark.low) - y(mark.high), width)
                            val top = (y(mark.low) + y(mark.high) - height) / 2
                            drawRoundRect(
                                colors.primary.copy(alpha = (if (isRange) 0.4f else 1f) * fade(mark, selected)),
                                Offset(x(mark) - width / 2, top),
                                Size(width, height),
                                CornerRadius(if (isRange) width / 2 else min(4.dp.toPx(), width / 2)),
                            )
                            // Small enough not to run into its neighbours.
                            if (isRange) drawDot(Offset(x(mark), y(mark.value)), colors.primary, surface, min(4.dp.toPx(), slot / 3))
                        }
                    }
                }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            footer()
        }
    }
}

private fun Density.plotArea(size: Size) = Rect(44.dp.toPx(), 8.dp.toPx(), size.width - 4.dp.toPx(), size.height - 24.dp.toPx())

private fun fade(
    mark: Mark,
    selected: Mark?,
) = if (selected == null || selected == mark) 1f else 0.4f

private fun DrawScope.drawRun(
    points: List<Offset>,
    color: Color,
    dash: PathEffect? = null,
) {
    if (points.size == 1) {
        drawCircle(color, 2.dp.toPx(), points.single())
        return
    }
    val path = Path()
    points.forEachIndexed { i, point -> if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y) }
    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
}

private fun DrawScope.drawDot(
    centre: Offset,
    color: Color,
    surface: Color,
    radius: Float = 4.dp.toPx(),
) {
    drawCircle(surface, radius * 1.5f, centre)
    drawCircle(color, radius, centre)
}

private fun DrawScope.drawBar(
    bar: Rect,
    color: Color,
) {
    val corner = CornerRadius(min(4.dp.toPx(), min(bar.width / 2, bar.height)))
    drawPath(Path().apply { addRoundRect(RoundRect(bar, topLeft = corner, topRight = corner)) }, color)
}
