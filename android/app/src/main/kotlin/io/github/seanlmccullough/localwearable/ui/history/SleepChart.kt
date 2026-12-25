package io.github.seanlmccullough.localwearable.ui.history

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.Stage
import io.github.seanlmccullough.localwearable.overview.StageRun
import io.github.seanlmccullough.localwearable.ui.durationText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The night as blocks, with a row for each stage, so nothing depends on telling colours apart.
 *
 * @param span what the chart covers, to line it up with others. The night itself if null
 */
@Composable
internal fun SleepChart(
    night: Night?,
    zone: ZoneId,
    span: TimeSpan? = null,
    footer: @Composable () -> Unit = {},
) {
    val time = remember(zone) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone) }

    fun clock(at: Long) = time.format(Instant.ofEpochSecond(at))
    var selected by remember(night) { mutableStateOf<StageRun?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sleep), style = MaterialTheme.typography.titleMedium)
            if (night == null) {
                Text(stringResource(R.string.no_data), style = MaterialTheme.typography.bodyLarge)
                footer()
                return@Column
            }
            val summary = stringResource(R.string.sleep_summary, durationText(night.minutesAsleep), clock(night.from), clock(night.until))
            val chosen =
                selected?.let { stringResource(R.string.sleep_run, stringResource(it.stage.title), clock(it.from), clock(it.until)) }
            Text(chosen ?: summary, style = MaterialTheme.typography.bodyLarge)

            val (start, end) = span ?: TimeSpan(night.from, night.until)
            val rows = Stage.entries.filter { it != Stage.OTHER || night.minutes(it) > 0 }
            val names = rows.map { stringResource(it.title) }
            val totals = rows.map { stringResource(R.string.sleep_total, stringResource(it.title), durationText(night.minutes(it))) }
            val colors = MaterialTheme.colorScheme
            val textStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
            val measurer = rememberTextMeasurer()
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height((rows.size * 36 + 24).dp)
                    .semantics { contentDescription = totals.joinToString() }
                    .pointerInput(night) {
                        detectTapGestures { touch ->
                            val left = LABELS.toPx()
                            val at = start + ((touch.x - left) / (size.width - RIGHT.toPx() - left) * (end - start)).toLong()
                            selected = night.runs.firstOrNull { at in it.from until it.until }
                        }
                    },
            ) {
                val left = LABELS.toPx()
                val right = size.width - RIGHT.toPx()
                val width = right - left
                val row = 36.dp.toPx()

                fun x(at: Long) = left + (at - start).toFloat() / (end - start) * width
                rows.forEachIndexed { i, stage ->
                    val text = measurer.measure(names[i], textStyle)
                    drawText(text, topLeft = Offset(0f, i * row + (row - text.size.height) / 2))
                    drawLine(colors.outlineVariant, Offset(left, (i + 1) * row), Offset(right, (i + 1) * row), 1.dp.toPx())
                    for (run in night.runs.filter { it.stage == stage }) {
                        val isFaded = selected != null && selected != run
                        drawRoundRect(
                            colors.primary.copy(alpha = if (isFaded) 0.4f else 1f),
                            Offset(x(run.from), i * row + 6.dp.toPx()),
                            Size((x(run.until) - x(run.from)).coerceAtLeast(1.dp.toPx()), row - 12.dp.toPx()),
                            CornerRadius(2.dp.toPx()),
                        )
                    }
                }
                // A tick each hour. The first and last times are always labelled, and hours between where they fit.
                val axis = rows.size * row
                val gap = 8.dp.toPx()
                val last = measurer.measure(clock(end), textStyle)
                val lastLeft = right - last.size.width
                var free = left
                for (at in listOf(start) + hoursBetween(start, end)) {
                    drawLine(colors.outline, Offset(x(at), axis), Offset(x(at), axis + 4.dp.toPx()), 1.dp.toPx())
                    val text = measurer.measure(clock(at), textStyle)
                    val textLeft = if (at == start) left else x(at) - text.size.width / 2f
                    if (textLeft >= free && textLeft + text.size.width <= lastLeft - gap) {
                        drawText(text, topLeft = Offset(textLeft, axis + 7.dp.toPx()))
                        free = textLeft + text.size.width + gap
                    }
                }
                drawLine(colors.outline, Offset(right, axis), Offset(right, axis + 4.dp.toPx()), 1.dp.toPx())
                drawText(last, topLeft = Offset(lastLeft, axis + 7.dp.toPx()))
            }
            Text(totals.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.sleep_note), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            footer()
        }
    }
}

private fun hoursBetween(
    start: Long,
    end: Long,
): List<Long> = generateSequence((start / 3600 + 1) * 3600) { it + 3600 }.takeWhile { it < end }.toList()

/** The same as in [ChartCard], so that charts of one period line up. */
private val LABELS = 44.dp
private val RIGHT = 4.dp

private val Stage.title: Int
    get() =
        when (this) {
            Stage.AWAKE -> R.string.stage_awake
            Stage.LIGHT -> R.string.stage_light
            Stage.DEEP -> R.string.stage_deep
            Stage.OTHER -> R.string.stage_other
        }
