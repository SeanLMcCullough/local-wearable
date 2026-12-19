package io.github.seanlmccullough.localwearable.ui.history

import android.content.res.Resources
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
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
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.ui.amountText
import io.github.seanlmccullough.localwearable.ui.durationText
import io.github.seanlmccullough.localwearable.ui.recording.hourLabels
import io.github.seanlmccullough.localwearable.ui.settings.Choice
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The charts over a week or longer. */
@Composable
fun TrendsRoute(modifier: Modifier = Modifier) {
    var span by rememberSaveable { mutableStateOf(Span.WEEK) }
    HistoryRoute(span, modifier) {
        Choice(listOf(Span.WEEK to R.string.week, Span.MONTH to R.string.month, Span.YEAR to R.string.year), span) { span = it }
    }
}

@Composable
fun HistoryRoute(
    span: Span,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val viewModel =
        viewModel<HistoryViewModel>(
            key = span.name,
            factory = viewModelFactory { initializer { HistoryViewModel(checkNotNull(this[APPLICATION_KEY]), span) } },
        )
    val history by viewModel.history.collectAsStateWithLifecycle()
    val daysOff by viewModel.daysOff.collectAsStateWithLifecycle()
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        header()
        val loaded = history
        if (loaded == null) {
            Text(stringResource(R.string.loading))
        } else {
            HistoryScreen(loaded, viewModel::earlier, viewModel::later) { SleepPatternCard(loaded, daysOff, viewModel::setDaysOff) }
        }
    }
}

@Composable
private fun HistoryScreen(
    history: History,
    onEarlier: () -> Unit,
    onLater: () -> Unit,
    sleepPattern: @Composable () -> Unit,
) {
    Text(
        title(history),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() },
    )
    if (history.span == Span.DAY && history.wornMinutes > 0) Text(stringResource(R.string.ring_worn, durationText(history.wornMinutes)))
    when (history.span) {
        Span.DAY -> {
            SleepChart(history.nights.single(), history.zone)
        }

        else -> {
            SleepTrendChart(history)
            SleepTimesChart(history)
            sleepPattern()
        }
    }
    HeartRateChart(history)
    StepsChart(history)
    history.activeEnergy?.let { ActiveEnergyChart(history, it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onEarlier) { Text(stringResource(R.string.earlier)) }
        TextButton(onLater, enabled = !history.isLatest) { Text(stringResource(R.string.later)) }
    }
}

@Composable
private fun title(history: History): String {
    val medium = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    return when (history.span) {
        Span.DAY -> history.last.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        else -> stringResource(R.string.date_range, history.first.format(medium), history.last.format(medium))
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

                else -> {
                    val ranges = history.heartRateRanges
                    ranges.mapIndexedNotNull { i, range ->
                        range?.let {
                            val text =
                                resources.getString(
                                    R.string.day_range,
                                    barName(history.span, it.start, resources),
                                    it.low,
                                    it.high,
                                    it.typical,
                                )
                            listOf(Mark((i + 0.5f) / ranges.size, it.typical, text, it.low, it.high))
                        }
                    }
                }
            }
        }
    val trend =
        remember(history) {
            if (history.span != Span.DAY) return@remember null
            splitAtGaps(history.heartRate).map { run ->
                smoothed(run).map { Mark(history.position(Instant.ofEpochSecond(it.at)), it.value, description = "") }
            }
        }
    val values = remember(history) { history.heartRate.map { it.value }.sorted() }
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
        note =
            when {
                !hasData -> null
                history.span == Span.DAY -> withShading(history, R.string.trend_note)
                history.span == Span.YEAR -> withShading(history, R.string.range_note_weeks)
                else -> withShading(history, R.string.range_note)
            },
        trend = trend,
        shaded = history.notWorn,
    )
}

/** Sleep, heart rate and steps on one chart. */
@Composable
internal fun DayPicture(
    history: History,
    footer: @Composable () -> Unit,
) {
    val marks = heartRateMarks(history)
    val asleep =
        listOfNotNull(
            history.nights.single()?.let {
                val from = history.position(Instant.ofEpochSecond(it.from)).coerceAtLeast(0f)
                from..history.position(Instant.ofEpochSecond(it.until)).coerceIn(from, 1f)
            },
        )
    val steps = history.stepBars.mapIndexed { i, bar -> Mark((i + 0.5f) / history.stepBars.size, bar.value ?: 0, "") }
    val legend =
        listOfNotNull(
            R.string.picture_heart_rate,
            R.string.picture_steps.takeIf { steps.any { it.value > 0 } },
            R.string.picture_sleep.takeIf { asleep.isNotEmpty() },
        )
    HeartRateLine(
        history,
        history.heartRate,
        marks,
        withShading(history, *legend.toTypedArray()),
        timeLabels(history),
        history.notWorn,
        asleep,
        steps,
        footer = footer,
    )
}

/** From midnight to 6 am, the part the overview sums up. */
@Composable
internal fun NightHeartRateChart(
    history: History,
    footer: @Composable () -> Unit,
) {
    val from = history.first.atStartOfDay(history.zone).toEpochSecond()
    val span =
        TimeSpan(
            from,
            history.first
                .atTime(6, 0)
                .atZone(history.zone)
                .toEpochSecond(),
        )
    val readings = history.heartRate.between(span.from, span.until)
    val resources = LocalResources.current

    fun position(at: Long) = (at - span.from).toFloat() / (span.until - span.from)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(history.zone)
    val runs = splitAtGaps(readings)
    val marks =
        runs.map { run ->
            run.map {
                Mark(
                    position(it.at),
                    it.value,
                    resources.getString(
                        R.string.value_at,
                        resources.getString(R.string.bpm, it.value),
                        time.format(Instant.ofEpochSecond(it.at)),
                    ),
                )
            }
        } to runs.map { run -> smoothed(run).map { Mark(position(it.at), it.value, "") } }
    HeartRateLine(
        history,
        readings,
        marks,
        stringResource(R.string.trend_note),
        hourLabels(span),
        emptyList(),
        emptyList(),
        emptyList(),
        R.string.night_heart_rate_title,
        footer = footer,
    )
}

@Composable
private fun HeartRateLine(
    history: History,
    readings: List<Reading>,
    marks: Pair<List<List<Mark>>, List<List<Mark>>>,
    note: String?,
    labels: List<ChartLabel>,
    shaded: List<ClosedFloatingPointRange<Float>>,
    bands: List<ClosedFloatingPointRange<Float>>,
    bars: List<Mark>,
    title: Int = R.string.today_so_far,
    footer: @Composable () -> Unit,
) {
    val values = remember(history, readings) { readings.map { it.value }.sorted() }
    val hasData = values.isNotEmpty()
    ChartCard(
        title = stringResource(title),
        summary =
            if (hasData) {
                stringResource(R.string.heart_rate_summary, values.first(), values.last(), values[values.size / 2])
            } else {
                stringResource(R.string.no_data)
            },
        type = ChartType.LINE,
        groups = marks.first,
        axis = if (hasData) Axis.around(values.first(), values.last()) else null,
        slots = 1,
        labels = labels,
        note = note.takeIf { hasData },
        trend = marks.second,
        shaded = shaded,
        bands = bands,
        footer = footer,
        bars = bars,
    )
}

/** Single readings, and the line that follows the middle of every five. */
@Composable
private fun heartRateMarks(history: History): Pair<List<List<Mark>>, List<List<Mark>>> {
    val resources = LocalResources.current
    return remember(history, resources) {
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(history.zone)
        val runs = splitAtGaps(history.heartRate)
        runs.map { run ->
            run.map {
                val at = Instant.ofEpochSecond(it.at)
                Mark(
                    history.position(at),
                    it.value,
                    resources.getString(R.string.value_at, resources.getString(R.string.bpm, it.value), time.format(at)),
                )
            }
        } to runs.map { run -> smoothed(run).map { Mark(history.position(Instant.ofEpochSecond(it.at)), it.value, "") } }
    }
}

/** Time asleep in minutes, for each day or as the average of each week. */
@Composable
private fun SleepTrendChart(history: History) {
    val resources = LocalResources.current
    val perBar = history.span.daysPerBar?.toInt() ?: 1
    val nights =
        history.nights.chunked(perBar).map { some ->
            val slept = some.mapNotNull { it?.minutesAsleep }
            if (slept.isEmpty()) 0 else slept.average().toInt()
        }
    val lengths = nights.map { durationText(it) }
    val groups =
        remember(history, resources) {
            listOf(
                nights.mapIndexed { i, slept ->
                    val name = barName(history.span, history.stepBars[i].start, resources)
                    Mark((i + 0.5f) / nights.size, slept, resources.getString(R.string.value_at, lengths[i], name))
                },
            )
        }
    val slept = history.nights.mapNotNull { it?.minutesAsleep }
    ChartCard(
        title = stringResource(R.string.sleep),
        summary =
            if (slept.isEmpty()) {
                stringResource(R.string.no_data)
            } else {
                stringResource(R.string.sleep_per_night, durationText(slept.average().toInt()))
            },
        type = ChartType.BARS,
        groups = groups,
        axis = if (slept.isEmpty()) null else Axis.hours(nights.max()),
        slots = nights.size,
        labels = timeLabels(history),
        note =
            when {
                slept.isEmpty() -> null
                history.span == Span.YEAR -> stringResource(R.string.sleep_hours_note_weeks)
                else -> stringResource(R.string.sleep_hours_note)
            },
        tickText = { (it / 60).toString() },
    )
}

@Composable
internal fun StepsChart(
    history: History,
    footer: @Composable () -> Unit = {},
) {
    val resources = LocalResources.current
    BarChart(
        title = R.string.steps,
        history = history,
        bars = history.stepBars,
        perDay = history.stepsPerDay,
        format = { resources.getQuantityString(R.plurals.step_count, it, it) },
        average = { resources.getString(R.string.steps_per_day, it) },
        footer = footer,
    )
}

@Composable
internal fun ActiveEnergyChart(
    history: History,
    energy: EnergyBars,
    footer: @Composable () -> Unit = {},
) {
    val resources = LocalResources.current
    val format = { amount: Int -> resources.getString(energy.unit.amountText, amount) }
    BarChart(
        title = R.string.active_energy,
        history = history,
        bars = energy.bars,
        perDay = energy.perDay,
        format = format,
        average = { resources.getString(R.string.energy_per_day, format(it)) },
        note = R.string.active_energy_note,
        footer = footer,
    )
}

@Composable
private fun BarChart(
    title: Int,
    history: History,
    bars: List<Bar>,
    perDay: Int?,
    format: (Int) -> String,
    average: (Int) -> String,
    note: Int? = null,
    footer: @Composable () -> Unit = {},
) {
    val resources = LocalResources.current
    val hour = hourFormat()
    val groups =
        remember(history, hour, resources) {
            listOf(
                bars.mapIndexed { i, bar ->
                    val time = if (history.span == Span.DAY) bar.start.format(hour) else barName(history.span, bar.start, resources)
                    val text = bar.value?.let(format) ?: resources.getString(R.string.no_data)
                    Mark((i + 0.5f) / bars.size, bar.value ?: 0, resources.getString(R.string.value_at, text, time))
                },
            )
        }
    val highest = bars.maxOf { it.value ?: 0 }
    ChartCard(
        title = stringResource(title),
        summary =
            when {
                perDay == null -> stringResource(R.string.no_data)
                history.span == Span.DAY -> format(perDay)
                else -> average(perDay)
            },
        type = ChartType.BARS,
        groups = groups,
        axis = if (perDay == null) null else Axis.fromZero(highest),
        slots = bars.size,
        labels = timeLabels(history),
        note =
            if (perDay == null) {
                null
            } else {
                withShading(history, note, R.string.weekly_average_note.takeIf { history.span == Span.YEAR })
            },
        footer = footer,
        shaded = history.notWorn,
    )
}

/** Joins up [notes], and explains the shading if there is any. */
@Composable
private fun withShading(
    history: History,
    vararg notes: Int?,
): String? =
    (notes.toList() + R.string.not_worn_note.takeIf { history.notWorn.isNotEmpty() })
        .filterNotNull()
        .takeIf { it.isNotEmpty() }
        ?.map { stringResource(it) }
        ?.joinToString(" ")

/** What to call a bar that covers a day or a week. */
internal fun barName(
    span: Span,
    start: ZonedDateTime,
    resources: Resources,
): String =
    when (span) {
        Span.YEAR -> resources.getString(R.string.week_from, start.format(shortDate()))
        Span.MONTH -> start.format(shortDate())
        else -> start.format(DateTimeFormatter.ofPattern("EEEE"))
    }

/** Day and month, in the order the phone's language puts them. */
internal fun shortDate(): DateTimeFormatter {
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
}

@Composable
internal fun hourFormat(): DateTimeFormatter {
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    return remember(is24Hour) { DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h a") }
}

@Composable
internal fun timeLabels(history: History): List<ChartLabel> {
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

            // Few enough that the dates don't run into each other.
            Span.MONTH, Span.YEAR -> {
                val every = if (history.span == Span.MONTH) 7 else 13
                bars.mapIndexedNotNull { i, bar ->
                    if (i % every == 0) ChartLabel((i + 0.5f) / bars.size, bar.start.format(shortDate())) else null
                }
            }
        }
    }
}
