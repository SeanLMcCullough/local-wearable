package io.github.seanlmccullough.localwearable.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.BATTERY_LOW
import io.github.seanlmccullough.localwearable.data.BatteryLevel
import io.github.seanlmccullough.localwearable.data.batteryLasts
import io.github.seanlmccullough.localwearable.ui.formatTime
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

private const val DATES_SHOWN = 5

/** The last month or less of [levels], which must be in order of time, and how long the rest should last. */
@Composable
internal fun BatteryChart(levels: List<BatteryLevel>) {
    val newest = levels.lastOrNull() ?: return
    val from = levels.first().at
    val length = (newest.at - from).coerceAtLeast(1)

    fun position(at: Long) = (at - from).toFloat() / length
    val resources = LocalResources.current
    val groups =
        remember(levels, resources) {
            listOf(
                levels.map {
                    val percent = resources.getString(R.string.percent, it.percent)
                    Mark(position(it.at), it.percent, resources.getString(R.string.value_at, percent, formatTime(it.at)))
                },
            )
        }
    val labels =
        remember(levels) {
            val zone = ZoneId.systemDefault()
            val first = Instant.ofEpochSecond(from).atZone(zone).toLocalDate()
            val midnights = generateSequence(first.plusDays(1)) { it.plusDays(1) }.map { it.atStartOfDay(zone) }
            val shown = midnights.takeWhile { it.toEpochSecond() <= newest.at }.toList()
            val every = shown.size / DATES_SHOWN + 1
            shown.filterIndexed { i, _ -> i % every == 0 }.map { ChartLabel(position(it.toEpochSecond()), it.format(shortDate())) }
        }
    ChartCard(
        title = stringResource(R.string.battery_title),
        summary = stringResource(R.string.battery_summary, newest.percent, outlook(newest, batteryLasts(levels))),
        type = ChartType.LINE,
        groups = groups,
        // A line needs two ends.
        axis = if (levels.size > 1) Axis(listOf(0, 25, 50, 75, 100)) else null,
        slots = 1,
        labels = labels,
        note = stringResource(R.string.battery_note, BATTERY_LOW),
    )
}

@Composable
private fun outlook(
    newest: BatteryLevel,
    lasts: Duration?,
): String {
    val days = (lasts?.toMinutes() ?: 0) / (24 * 60f)
    return when {
        newest.percent <= BATTERY_LOW -> stringResource(R.string.battery_charge_soon)
        lasts == null -> stringResource(R.string.battery_learning)
        days < 1 -> stringResource(R.string.battery_under_a_day)
        else -> pluralStringResource(R.plurals.battery_days, days.roundToInt(), days.roundToInt())
    }
}
