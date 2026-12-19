package io.github.seanlmccullough.localwearable.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.ui.durationText
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

/** The ring works in quarter hours, so anything finer would be made up. */
private fun rounded(minutes: Int) = (minutes / 15f).roundToInt() * 15

/** Minutes from midnight, which can be negative, as a time on the clock. */
private fun clock(minutes: Int): LocalTime = LocalTime.MIDNIGHT.plusMinutes(minutes.toLong())

/** From falling asleep to waking up, with the evening at the top. */
@Composable
internal fun SleepTimesChart(history: History) {
    val resources = LocalResources.current
    val time = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
    val bars = history.sleepTimes
    val known = bars.filterNotNull()
    val groups =
        remember(history, resources) {
            bars.mapIndexedNotNull { i, times ->
                times?.let {
                    val text =
                        resources.getString(
                            R.string.times_on,
                            time.format(clock(it.from)),
                            time.format(clock(it.until)),
                            barName(history.span, history.stepBars[i].start, resources),
                        )
                    // Upside down, because later is further down.
                    listOf(Mark((i + 0.5f) / bars.size, -it.middle, text, low = -it.until, high = -it.from))
                }
            }
        }
    val hour = hourFormat()
    ChartCard(
        title = stringResource(R.string.sleep_times),
        summary =
            history.sleepPattern?.usual?.let {
                stringResource(R.string.usual_times, time.format(clock(it.from)), time.format(clock(it.until)))
            } ?: stringResource(if (known.isEmpty()) R.string.no_data else R.string.few_nights),
        type = ChartType.SPANS,
        groups = groups,
        axis = if (known.isEmpty()) null else Axis.clock(-known.maxOf { it.until }, -known.minOf { it.from }),
        slots = bars.size,
        labels = timeLabels(history),
        note =
            when {
                known.isEmpty() -> null
                history.span == Span.YEAR -> stringResource(R.string.sleep_times_note_weeks)
                else -> stringResource(R.string.sleep_times_note)
            },
        tickText = { clock(-it).format(hour) },
    )
}

/** How steady sleep times are, in words. */
@Composable
internal fun SleepPatternCard(
    history: History,
    daysOff: Set<DayOfWeek>,
    onDaysOff: (Set<DayOfWeek>) -> Unit,
) {
    val pattern = history.sleepPattern ?: return
    val locale = LocalConfiguration.current.locales[0]
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.sleep_pattern),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Fact(
                pattern.regularity?.let { stringResource(R.string.regularity, it) } ?: stringResource(R.string.regularity_unknown),
                stringResource(if (pattern.regularity == null) R.string.regularity_needs else R.string.regularity_note),
            )
            val later = pattern.laterOnDaysOff?.let(::rounded)
            Fact(
                when {
                    later == null -> stringResource(R.string.days_off_unknown)
                    later == 0 -> stringResource(R.string.days_off_same)
                    later > 0 -> stringResource(R.string.days_off_later, durationText(later))
                    else -> stringResource(R.string.days_off_earlier, durationText(-later))
                },
                when {
                    daysOff.isEmpty() -> stringResource(R.string.days_off_none)
                    later == null -> stringResource(R.string.days_off_needs, names(daysOff, locale))
                    else -> stringResource(R.string.days_off_note, names(daysOff, locale))
                },
            )
            OutlinedButton({ isChoosing = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.choose_days_off)) }
        }
    }
    if (isChoosing) DaysOffDialog(daysOff, onDaysOff) { isChoosing = false }
}

@Composable
private fun Fact(
    text: String,
    explanation: String,
) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun week(locale: Locale): List<DayOfWeek> = WeekFields.of(locale).firstDayOfWeek.let { first -> (0L..6L).map { first + it } }

private fun names(
    days: Set<DayOfWeek>,
    locale: Locale,
): String = week(locale).filter { it in days }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) }

@Composable
private fun DaysOffDialog(
    chosen: Set<DayOfWeek>,
    onChange: (Set<DayOfWeek>) -> Unit,
    onDone: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.days_off)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.days_off_help))
                for (day in week(locale)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(day in chosen, role = Role.Checkbox) { onChange(if (it) chosen + day else chosen - day) }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(day in chosen, onCheckedChange = null)
                        Text(day.getDisplayName(TextStyle.FULL_STANDALONE, locale))
                    }
                }
            }
        },
        confirmButton = { TextButton(onDone) { Text(stringResource(R.string.done)) } },
    )
}
