package io.github.seanlmccullough.localwearable.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Range
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun TodayRoute(
    viewModel: TodayViewModel,
    modifier: Modifier = Modifier,
) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    val pair = rememberPairing(onPaired = viewModel::pair, onProblem = { problem = it })
    TodayScreen(
        today = today,
        problem = problem?.let { stringResource(it) },
        onPair = {
            problem = null
            pair()
        },
        onSync = viewModel::sync,
        onMeasure = viewModel::measure,
        onShareLog = { scope.launch { context.startActivity(viewModel.shareLogIntent()) } },
        modifier = modifier,
    )
}

@Composable
fun TodayScreen(
    today: Today?,
    problem: String?,
    onPair: () -> Unit,
    onSync: () -> Unit,
    onMeasure: () -> Unit,
    onShareLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            today == null -> Unit
            today.ring == null -> Welcome(onPair)
            else -> Summary(today, today.ring, onPair, onSync, onMeasure)
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = onShareLog) { Text(stringResource(R.string.share_log)) }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Welcome(onPair: () -> Unit) {
    Title(stringResource(R.string.welcome_title))
    Text(stringResource(R.string.welcome_body))
    Button(onClick = onPair) { Text(stringResource(R.string.find_ring)) }
}

@Composable
private fun Summary(
    today: Today,
    ring: Ring,
    onPair: () -> Unit,
    onSync: () -> Unit,
    onMeasure: () -> Unit,
) {
    val busy = today.sync.running || today.measure.running
    Text(ring.lastSyncedAt?.let { stringResource(R.string.last_synced, formatTime(it)) } ?: stringResource(R.string.never_synced))
    today.sync.error?.let {
        Text(stringResource(R.string.sync_failed, it), color = MaterialTheme.colorScheme.error)
    }
    MetricCard(R.string.heart_rate, today.heartRate?.let { stringResource(R.string.bpm, it.value) }) {
        today.heartRate?.let { Text(stringResource(R.string.measured_at, formatTime(it.at))) }
        today.heartRateRange?.let { Text(stringResource(R.string.range_today, it.min, it.max)) }
    }
    MetricCard(R.string.steps, "%,d".format(today.steps))
    MetricCard(R.string.blood_oxygen, today.bloodOxygen?.let { stringResource(R.string.percent, it.value) }) {
        today.bloodOxygen?.let { Text(stringResource(R.string.measured_at, formatTime(it.at))) }
        today.measure.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (today.measure.running) Text(stringResource(R.string.keep_still))
        OutlinedButton(onClick = onMeasure, enabled = !busy) {
            Text(stringResource(if (today.measure.running) R.string.measuring else R.string.measure_now))
        }
    }
    MetricCard(R.string.battery, ring.batteryPercent?.let { stringResource(R.string.percent, it) })
    Button(onClick = onSync, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (today.sync.running) R.string.syncing else R.string.sync_now))
    }
    TextButton(onClick = onPair, enabled = !busy) { Text(stringResource(R.string.change_ring)) }
}

@Composable
private fun MetricCard(
    label: Int,
    value: String?,
    details: @Composable ColumnScope.() -> Unit = {},
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
            Text(value ?: stringResource(R.string.no_data), style = MaterialTheme.typography.headlineMedium)
            details()
        }
    }
}

/** Local time, with the date when it isn't today. */
private fun formatTime(epochSecond: Long): String {
    val local = Instant.ofEpochSecond(epochSecond).atZone(ZoneId.systemDefault())
    val formatter =
        if (local.toLocalDate() == LocalDate.now()) {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        } else {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        }
    return formatter.format(local)
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TodayPreview() {
    val ring = Ring("02:00:00:00:00:01", "Ring", batteryPercent = 75, lastSyncedAt = 1_767_286_800)
    val heartRate = Reading(ring.id, Metric.HEART_RATE, 1_767_286_800, 72)
    MaterialTheme {
        TodayScreen(Today(ring, heartRate, Range(58, 104), 4321, null, Task(), Task()), null, {}, {}, {}, {})
    }
}
