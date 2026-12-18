package io.github.seanlmccullough.localwearable.ui.history

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seanlmccullough.localwearable.R
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun HistoryRoute(
    span: Span,
    modifier: Modifier = Modifier,
) {
    val viewModel =
        viewModel<HistoryViewModel>(
            key = span.name,
            factory = viewModelFactory { initializer { HistoryViewModel(checkNotNull(this[APPLICATION_KEY]), span) } },
        )
    val history by viewModel.history.collectAsStateWithLifecycle()
    history?.let { HistoryScreen(it, viewModel::earlier, viewModel::later, modifier) }
}

@Composable
fun HistoryScreen(
    history: History,
    onEarlier: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            title(history),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        HeartRateChart(history)
        StepsChart(history)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onEarlier) { Text(stringResource(R.string.earlier)) }
            TextButton(onLater, enabled = !history.isLatest) { Text(stringResource(R.string.later)) }
        }
    }
}

@Composable
private fun title(history: History): String {
    val medium = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    return when (history.span) {
        Span.DAY -> history.last.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        Span.WEEK -> stringResource(R.string.date_range, history.first.format(medium), history.last.format(medium))
    }
}

@Composable
private fun HeartRateChart(history: History) {
    val resources = LocalResources.current
    val groups =
        remember(history, resources) {
            when (history.span) {
                Span.DAY -> {
                    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(history.zone)
                    splitAtGaps(history.heartRate).map { run ->
                        run.map {
                            val at = Instant.ofEpochSecond(it.at)
                            val bpm = resources.getString(R.string.bpm, it.value)
                            Mark(history.position(at), it.value, resources.getString(R.string.value_at, bpm, time.format(at)))
                        }
                    }
                }

                Span.WEEK -> {
                    history.heartRateByDay.mapIndexedNotNull { i, day ->
                        day?.let {
                            val text = resources.getString(R.string.day_range, weekday(it.start), it.low, it.high, it.typical)
                            listOf(Mark((i + 0.5f) / history.span.days, it.typical, text, it.low, it.high))
                        }
                    }
                }
            }
        }
    val values = history.heartRate.map { it.value }.sorted()
    val hasData = values.isNotEmpty()
    ChartCard(
        title = stringResource(R.string.heart_rate),
        summary =
            if (hasData) {
                stringResource(R.string.heart_rate_summary, values.first(), values.last(), values[values.size / 2])
            } else {
                stringResource(R.string.no_data)
            },
        type = if (history.span == Span.DAY) ChartType.LINE else ChartType.RANGES,
        groups = groups,
        axis = if (hasData) Axis.around(values.first(), values.last()) else null,
        slots = history.stepBars.size,
        labels = timeLabels(history),
        note = if (history.span == Span.WEEK && hasData) stringResource(R.string.range_note) else null,
    )
}

@Composable
private fun StepsChart(history: History) {
    val resources = LocalResources.current
    val hour = hourFormat()
    val bars = history.stepBars
    val marks =
        remember(history, hour, resources) {
            bars.mapIndexed { i, bar ->
                val time = if (history.span == Span.DAY) bar.start.format(hour) else weekday(bar.start)
                val steps = resources.getQuantityString(R.plurals.step_count, bar.value, bar.value)
                Mark((i + 0.5f) / bars.size, bar.value, resources.getString(R.string.value_at, steps, time))
            }
        }
    val groups = remember(marks) { listOf(marks) }
    val total = bars.sumOf { it.value }
    ChartCard(
        title = stringResource(R.string.steps),
        summary =
            when {
                total == 0 -> stringResource(R.string.no_data)
                history.span == Span.DAY -> pluralStringResource(R.plurals.step_count, total, total)
                else -> stringResource(R.string.steps_per_day, total / bars.count { it.value > 0 })
            },
        type = ChartType.BARS,
        groups = groups,
        axis = if (total == 0) null else Axis.fromZero(bars.maxOf { it.value }),
        slots = bars.size,
        labels = timeLabels(history),
    )
}

private fun weekday(day: ZonedDateTime): String = day.format(DateTimeFormatter.ofPattern("EEEE"))

@Composable
private fun hourFormat(): DateTimeFormatter {
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    return remember(is24Hour) { DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h a") }
}

@Composable
private fun timeLabels(history: History): List<ChartLabel> {
    val hour = hourFormat()
    return remember(history, hour) {
        val bars = history.stepBars
        when (history.span) {
            Span.DAY -> {
                bars
                    .filter { it.start.hour % 6 == 0 }
                    .map { ChartLabel(history.position(it.start.toInstant()), it.start.format(hour)) }
            }

            Span.WEEK -> {
                val day = DateTimeFormatter.ofPattern("EEE")
                bars.mapIndexed { i, bar -> ChartLabel((i + 0.5f) / bars.size, bar.start.format(day)) }
            }
        }
    }
}
