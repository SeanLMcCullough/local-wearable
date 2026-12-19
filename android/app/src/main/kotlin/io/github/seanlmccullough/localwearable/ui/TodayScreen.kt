package io.github.seanlmccullough.localwearable.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.Alignment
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
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.overview.Topic
import io.github.seanlmccullough.localwearable.sync.SyncStatus
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
import io.github.seanlmccullough.localwearable.ui.ring.RingIllustration
import io.github.seanlmccullough.localwearable.ui.ring.RingPose
import io.github.seanlmccullough.localwearable.ui.ring.RingSize
import io.github.seanlmccullough.localwearable.ui.ring.shownFinish
import io.github.seanlmccullough.localwearable.ui.ring.size
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun TodayRoute(
    viewModel: TodayViewModel,
    onAddProfile: () -> Unit,
    onOpen: (Topic) -> Unit,
    recordings: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    TodayScreen(
        today = today,
        onSync = viewModel::sync,
        onMeasure = viewModel::measure,
        onAddProfile = onAddProfile,
        onOpen = onOpen,
        recordings = recordings,
        ringActions = {
            RingActions(viewModel, R.string.find_ring)
            ShareLogButton(viewModel)
        },
        modifier = modifier,
    )
}

@Composable
fun TodayScreen(
    today: Today?,
    onSync: () -> Unit,
    onMeasure: () -> Unit,
    onAddProfile: () -> Unit,
    onOpen: (Topic) -> Unit,
    recordings: @Composable () -> Unit,
    ringActions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            today == null -> Unit
            today.ring == null -> Welcome(ringActions)
            else -> Summary(today, today.ring, onSync, onMeasure, onAddProfile, onOpen, recordings)
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ColumnScope.Welcome(ringActions: @Composable () -> Unit) {
    RingIllustration(RingFinish.SILVER, RingSize.MEDIUM, RingPose.STANDING, 180.dp, Modifier.align(Alignment.CenterHorizontally))
    Title(stringResource(R.string.welcome_title))
    Text(stringResource(R.string.welcome_body))
    Step(1, R.string.pair_step_1)
    Step(2, R.string.pair_step_2)
    Step(3, R.string.pair_step_3)
    Step(4, R.string.pair_step_4)
    ringActions()
}

@Composable
private fun Summary(
    today: Today,
    ring: Ring,
    onSync: () -> Unit,
    onMeasure: () -> Unit,
    onAddProfile: () -> Unit,
    onOpen: (Topic) -> Unit,
    recordings: @Composable () -> Unit,
) {
    val isSyncing = today.sync?.isSyncing == true
    val busy = isSyncing || today.measure.running
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { today.sync?.let { SyncTimes(it) } }
        RingIllustration(ring.shownFinish, ring.size, RingPose.LYING, 88.dp)
    }
    if (today.isRecording) recordings() else SyncButton(today, isSyncing, busy, onSync)
    OverviewCard(today.overview, onOpen)
    if (!today.isRecording) recordings()
    MetricCard(R.string.heart_rate, today.heartRate?.let { stringResource(R.string.bpm, it.value) }) {
        today.heartRate?.let { Text(stringResource(R.string.measured_at, formatTime(it.at))) }
        today.heartRateRange?.let { Text(stringResource(R.string.range_today, it.min, it.max)) }
    }
    MetricCard(R.string.steps, today.steps?.let { "%,d".format(it) }) {
        if (today.steps == null) Text(stringResource(R.string.not_worn_today))
    }
    EnergyCard(today.energy, onAddProfile)
    MetricCard(R.string.blood_oxygen, today.bloodOxygen?.let { stringResource(R.string.percent, it.value) }) {
        today.bloodOxygen?.let { Text(stringResource(R.string.measured_at, formatTime(it.at))) }
        today.measure.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (today.measure.running) Text(stringResource(R.string.keep_still))
        OutlinedButton(onClick = onMeasure, enabled = !busy && !today.isRecording) {
            Text(stringResource(if (today.measure.running) R.string.measuring else R.string.measure_now))
        }
    }
    MetricCard(R.string.battery, ring.batteryPercent?.let { stringResource(R.string.percent, it) })
}

@Composable
private fun SyncButton(
    today: Today,
    isSyncing: Boolean,
    busy: Boolean,
    onSync: () -> Unit,
) {
    if (today.sync?.isLate == true) LateNotice(today.sync)
    val label = @Composable { Text(stringResource(if (isSyncing) R.string.syncing else R.string.sync_now)) }
    // Stands out only when pressing it might help.
    if (today.sync?.isLate == true || today.sync?.lastSyncedAt == null) {
        Button(onSync, Modifier.fillMaxWidth(), enabled = !busy) { label() }
    } else {
        OutlinedButton(onSync, Modifier.fillMaxWidth(), enabled = !busy) { label() }
    }
}

@Composable
private fun SyncTimes(status: SyncStatus) {
    Text(
        status.lastSyncedAt?.let { stringResource(R.string.last_synced, formatTime(it)) } ?: stringResource(R.string.never_synced),
    )
    val failure = status.failure
    val detail =
        when {
            status.isSyncing -> stringResource(R.string.syncing)

            // The notice explains lateness in full.
            failure != null && !status.isLate -> stringResource(R.string.last_try_failed, formatTime(failure.at), failure.reason)

            else -> null
        }
    detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (!status.isSyncing) {
        Text(
            status.nextAt?.let { stringResource(R.string.next_sync, formatTime(it)) } ?: stringResource(R.string.next_sync_due),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun LateNotice(status: SyncStatus) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.sync_late), style = MaterialTheme.typography.titleMedium)
            status.failure?.let { Text(stringResource(R.string.last_try_failed, formatTime(it.at), it.reason)) }
            Text(stringResource(R.string.sync_late_help))
        }
    }
}

@Composable
private fun EnergyCard(
    energy: EnergyToday?,
    onAddProfile: () -> Unit,
) {
    if (energy == null) {
        MetricCard(R.string.energy, null) {
            Text(stringResource(R.string.energy_needs_profile))
            OutlinedButton(onClick = onAddProfile) { Text(stringResource(R.string.add_profile)) }
        }
        return
    }
    MetricCard(R.string.energy, energyText(energy.unit, energy.resting + (energy.active ?: 0))) {
        val active = energy.active?.let { energyText(energy.unit, it) } ?: stringResource(R.string.no_data).lowercase()
        Text(stringResource(R.string.energy_active, active))
        Text(stringResource(R.string.energy_resting, energyText(energy.unit, energy.resting)))
        Text(stringResource(R.string.energy_estimate), style = MaterialTheme.typography.bodySmall)
    }
}

internal val EnergyUnit.amountText: Int
    get() =
        when (this) {
            EnergyUnit.KILOJOULES -> R.string.amount_kilojoules
            EnergyUnit.CALORIES -> R.string.amount_calories
        }

@Composable
internal fun energyText(
    unit: EnergyUnit,
    amount: Int,
): String = stringResource(unit.amountText, amount)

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
internal fun formatTime(epochSecond: Long): String {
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
        TodayScreen(Today(ring, heartRate, Range(58, 104), 4321, null, null, Task(), EnergyToday(EnergyUnit.KILOJOULES, 5400, 1200)), {
        }, {}, {}, {}, {}, {})
    }
}
