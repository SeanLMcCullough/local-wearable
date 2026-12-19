package io.github.seanlmccullough.localwearable.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.ui.history.ActiveEnergyChart
import io.github.seanlmccullough.localwearable.ui.history.DayPicture
import io.github.seanlmccullough.localwearable.ui.history.HistoryViewModel
import io.github.seanlmccullough.localwearable.ui.history.NightHeartRateChart
import io.github.seanlmccullough.localwearable.ui.history.SleepChart
import io.github.seanlmccullough.localwearable.ui.history.Span
import io.github.seanlmccullough.localwearable.ui.history.StepsChart

/** What can be opened up on the Today tab. */
enum class Detail {
    HEART_RATE,
    STEPS,
    ENERGY,
    BLOOD_OXYGEN,
    SLEEP,
    NIGHT_HEART_RATE,
}

/**
 * A closer look at today, without leaving the tab.
 *
 * @param onMeasure null while the ring is busy
 */
@Composable
internal fun DetailPanel(
    detail: Detail,
    today: Today,
    onMeasure: (() -> Unit)?,
    onOpenDay: () -> Unit,
    onOpenTrends: () -> Unit,
) {
    // Its own copy, because the Day tab may be showing another day.
    val viewModel =
        viewModel<HistoryViewModel>(
            key = "today",
            factory = viewModelFactory { initializer { HistoryViewModel(checkNotNull(this[APPLICATION_KEY]), Span.DAY) } },
        )
    val loaded by viewModel.history.collectAsStateWithLifecycle()
    val links =
        @Composable {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onOpenDay, Modifier.weight(1f)) { Text(stringResource(R.string.whole_day)) }
                OutlinedButton(onOpenTrends, Modifier.weight(1f)) { Text(stringResource(R.string.trends)) }
            }
        }
    val history = loaded
    when {
        detail == Detail.BLOOD_OXYGEN -> OxygenPanel(today, onMeasure)
        history == null -> Text(stringResource(R.string.loading), Modifier.padding(16.dp))
        detail == Detail.HEART_RATE -> DayPicture(history, links)
        detail == Detail.STEPS -> StepsChart(history, links)
        detail == Detail.ENERGY -> history.activeEnergy?.let { ActiveEnergyChart(history, it, links) }
        detail == Detail.SLEEP -> SleepChart(history.nights.single(), history.zone, footer = links)
        detail == Detail.NIGHT_HEART_RATE -> NightHeartRateChart(history, links)
    }
}

@Composable
private fun OxygenPanel(
    today: Today,
    onMeasure: (() -> Unit)?,
) {
    val readings = today.recentOxygen
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.blood_oxygen), style = MaterialTheme.typography.titleMedium)
            Button({ onMeasure?.invoke() }, Modifier.fillMaxWidth(), enabled = onMeasure != null) {
                Text(stringResource(if (today.measure.running) R.string.measuring else R.string.measure_now))
            }
            if (today.measure.running) Text(stringResource(R.string.keep_still))
            today.measure.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (readings.isEmpty()) Text(stringResource(R.string.no_data))
            for (reading in readings) {
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime(reading.at), Modifier.weight(1f))
                    Text(stringResource(R.string.percent, reading.value))
                }
            }
            Text(stringResource(R.string.oxygen_when), style = MaterialTheme.typography.bodySmall)
        }
    }
}
