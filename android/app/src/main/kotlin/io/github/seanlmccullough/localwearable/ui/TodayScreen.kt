package io.github.seanlmccullough.localwearable.ui

import android.content.res.Configuration
import android.text.format.DateFormat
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
import androidx.compose.ui.text.style.TextAlign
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
import java.util.Locale

@Composable
fun TodayRoute(
    viewModel: TodayViewModel,
    onAddProfile: () -> Unit,
    onOpenDay: () -> Unit,
    onOpenTrends: () -> Unit,
    recordings: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    insights: @Composable () -> Unit = {},
) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    TodayScreen(
        today = today,
        onSync = viewModel::sync,
        onMeasure = viewModel::measure,
        onResume = viewModel::resumeRing,
        onAddProfile = onAddProfile,
        onOpenDay = onOpenDay,
        onOpenTrends = onOpenTrends,
        recordings = recordings,
        ringActions = {
            RingActions(viewModel, R.string.find_ring)
            ShareLogButton(viewModel)
        },
        modifier = modifier,
        insights = insights,
    )
}

@Composable
fun TodayScreen(
    today: Today?,
    onSync: () -> Unit,
    onMeasure: () -> Unit,
    onResume: () -> Unit,
    onAddProfile: () -> Unit,
    onOpenDay: () -> Unit,
    onOpenTrends: () -> Unit,
    recordings: @Composable () -> Unit,
    ringActions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    insights: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            today == null -> Unit
            today.ring == null -> Welcome(ringActions)
            else -> Summary(today, today.ring, onSync, onMeasure, onResume, onAddProfile, onOpenDay, onOpenTrends, recordings, insights)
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
    onResume: () -> Unit,
    onAddProfile: () -> Unit,
    onOpenDay: () -> Unit,
    onOpenTrends: () -> Unit,
    recordings: @Composable () -> Unit,
    insights: @Composable () -> Unit,
) {
    val isBusy = today.sync?.isSyncing == true || today.measure.running || today.isRecording || today.pausedSince != null
    Header(today, ring, onSync.takeUnless { isBusy })
    if (today.pausedSince != null) {
        PausedCard(today.pausedSince, onResume)
    } else if (today.sync?.isLate == true && !today.isRecording) {
        LateNotice(today.sync)
    }
    if (today.isRecording) recordings()
    insights()
    var open by rememberSaveable { mutableStateOf<Detail?>(null) }
    val toggle = { detail: Detail -> open = detail.takeIf { it != open } }
    val panel = @Composable { detail: Detail -> DetailPanel(detail, today, onMeasure.takeUnless { isBusy }, onOpenDay, onOpenTrends) }
    // Steps are compared on their own tile.
    OverviewCard(today.overview.filter { it.topic != Topic.STEPS }, open, toggle, panel)
    TodayTiles(today, onAddProfile, open, toggle, panel)
    if (!today.isRecording && today.pausedSince == null) recordings()
}

/** The ring, how full it is, and when it was last read. */
@Composable
private fun Header(
    today: Today,
    ring: Ring,
    onSync: (() -> Unit)?,
) {
    val status = today.sync
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RingIllustration(ring.shownFinish, ring.size, RingPose.LYING, 64.dp)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                status?.lastSyncedAt?.let { stringResource(R.string.last_synced, formatTime(it)) } ?: stringResource(R.string.never_synced),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            val battery = ring.batteryPercent?.let { stringResource(R.string.ring_battery, it) }
            val next =
                status?.takeUnless { it.isSyncing || today.isRecording || today.pausedSince != null }?.let {
                    it.nextAt?.let { at -> stringResource(R.string.next_sync, formatTime(at)) } ?: stringResource(R.string.next_sync_due)
                }
            Text(listOfNotNull(battery, next).joinToString(" · "), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            // The notice explains lateness in full.
            status?.failure?.takeIf { !status.isLate && !status.isSyncing }?.let {
                Text(
                    stringResource(R.string.last_try_failed, formatTime(it.at), it.reason),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
        val label = @Composable { Text(stringResource(if (status?.isSyncing == true) R.string.syncing else R.string.sync_now)) }
        // Stands out only when pressing it might help.
        if (!today.isRecording && (status?.isLate == true || status?.lastSyncedAt == null)) {
            Button({ onSync?.invoke() }, enabled = onSync != null) { label() }
        } else {
            OutlinedButton({ onSync?.invoke() }, enabled = onSync != null) { label() }
        }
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

/** Local time, with the date when it isn't today, and the year when it isn't this one. */
internal fun formatTime(epochSecond: Long): String {
    val local = Instant.ofEpochSecond(epochSecond).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(local)
    if (local.toLocalDate() == today) return time
    val locale = Locale.getDefault()
    val pattern = DateFormat.getBestDateTimePattern(locale, if (local.year == today.year) "EEEdMMM" else "dMMMy")
    return "${DateTimeFormatter.ofPattern(pattern, locale).format(local)}, $time"
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TodayPreview() {
    val ring = Ring("02:00:00:00:00:01", "Ring", batteryPercent = 75, lastSyncedAt = 1_767_286_800)
    val heartRate = Reading(ring.id, Metric.HEART_RATE, 1_767_286_800, 72)
    MaterialTheme {
        TodayScreen(
            Today(
                ring,
                heartRate,
                Range(58, 104),
                4321,
                emptyList(),
                null,
                Task(),
                EnergyToday(EnergyUnit.KILOJOULES, 5400, 1200),
            ),
            {
            },
            {},
            {},
            {},
            {},
            {},
            {},
            {},
        )
    }
}
