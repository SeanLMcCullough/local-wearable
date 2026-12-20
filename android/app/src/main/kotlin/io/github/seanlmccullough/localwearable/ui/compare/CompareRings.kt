package io.github.seanlmccullough.localwearable.ui.compare

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.ui.Step
import io.github.seanlmccullough.localwearable.ui.durationText
import io.github.seanlmccullough.localwearable.ui.formatTime
import io.github.seanlmccullough.localwearable.ui.history.Axis
import io.github.seanlmccullough.localwearable.ui.history.ChartCard
import io.github.seanlmccullough.localwearable.ui.history.ChartType
import io.github.seanlmccullough.localwearable.ui.history.Mark
import io.github.seanlmccullough.localwearable.ui.history.SecondLine
import io.github.seanlmccullough.localwearable.ui.history.smoothed
import io.github.seanlmccullough.localwearable.ui.history.splitAtGaps
import io.github.seanlmccullough.localwearable.ui.recording.hourLabels
import io.github.seanlmccullough.localwearable.ui.rememberPairing
import io.github.seanlmccullough.localwearable.ui.settings.Choice
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Two rings on the same person, to see how far they agree. */
@Composable
internal fun CompareRings(viewModel: CompareViewModel = viewModel()) {
    val extra by viewModel.extra.collectAsStateWithLifecycle()
    Text(stringResource(R.string.compare_help))
    val ring = extra
    if (ring == null) {
        AddRing(viewModel)
        return
    }
    val span by viewModel.span.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val comparison by viewModel.comparison.collectAsStateWithLifecycle()
    Choice(listOf(ComparedSpan.NIGHT to R.string.last_night, ComparedSpan.LAST_DAY to R.string.last_24_hours), span, viewModel::show)
    ring.lastError?.takeUnless { isSyncing }?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    comparison?.let {
        HeartRates(it)
        Agreement(it)
    }
    SecondRing(ring, viewModel)
}

@Composable
private fun AddRing(viewModel: CompareViewModel) {
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val pair =
        rememberPairing(
            R.string.pick_second_title,
            exclude = viewModel.mainAddress.collectAsStateWithLifecycle().value,
            onPaired = { address, name -> scope.launch { if (!viewModel.add(address, name)) problem = R.string.already_your_ring } },
            onProblem = { problem = it },
        )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.borrow_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Step(1, R.string.borrow_step_1)
            Step(2, R.string.borrow_step_2)
            Step(3, R.string.borrow_step_3)
        }
    }
    Button(
        {
            problem = null
            pair()
        },
        Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.add_second_ring)) }
    problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun HeartRates(comparison: Comparison) {
    val resources = LocalResources.current
    val main = comparison.main.heartRate
    val other = comparison.other.heartRate
    val mainName = stringResource(R.string.your_ring)
    val otherName = stringResource(R.string.second_ring)
    val lines =
        remember(comparison, resources) {
            fun dots(
                readings: List<Reading>,
                name: String,
            ) = splitAtGaps(readings).map { run ->
                run.map {
                    val text = resources.getString(R.string.bpm_from, it.value, name, formatTime(it.at))
                    Mark(comparison.span.position(it.at), it.value, text)
                }
            }

            fun line(readings: List<Reading>) =
                splitAtGaps(readings).map { run -> smoothed(run).map { Mark(comparison.span.position(it.at), it.value, "") } }
            Triple(dots(main, mainName), line(main), SecondLine(dots(other, otherName), line(other)))
        }
    val values = (main + other).map { it.value }
    ChartCard(
        title = stringResource(R.string.heart_rate),
        summary = agreementText(comparison),
        type = ChartType.LINE,
        groups = lines.first,
        axis = if (values.isEmpty()) null else Axis.around(values.min(), values.max()),
        slots = 1,
        labels = hourLabels(comparison.span),
        trend = lines.second,
        second = lines.third,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)) {
            Key(mainName, MaterialTheme.colorScheme.primary, isDashed = false)
            Key(otherName, MaterialTheme.colorScheme.tertiary, isDashed = true)
        }
    }
}

private fun TimeSpan.position(at: Long) = (at - from).toFloat() / (until - from)

@Composable
private fun agreementText(comparison: Comparison): String {
    val agreement = comparison.agreement ?: return stringResource(R.string.compare_waiting)
    val difference = agreement.difference
    return when {
        abs(difference) <= 1 -> stringResource(R.string.rings_agree)
        difference > 0 -> stringResource(R.string.second_reads_higher, difference)
        else -> stringResource(R.string.second_reads_lower, -difference)
    }
}

@Composable
private fun Key(
    name: String,
    color: Color,
    isDashed: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(DpSize(24.dp, 2.dp))) {
            val dash = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = dash)
        }
        Text(name, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Agreement(comparison: Comparison) {
    val main = comparison.main
    val other = comparison.other
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Line(stringResource(R.string.heart_rate), stringResource(R.string.your_ring), stringResource(R.string.second_ring))
            HorizontalDivider()
            Line(stringResource(R.string.typical_heart_rate), bpm(main.typical), bpm(other.typical))
            Line(
                stringResource(R.string.lowest),
                bpm(main.heartRate.minOfOrNull { it.value }),
                bpm(other.heartRate.minOfOrNull { it.value }),
            )
            Line(
                stringResource(R.string.highest),
                bpm(main.heartRate.maxOfOrNull { it.value }),
                bpm(other.heartRate.maxOfOrNull { it.value }),
            )
            comparison.agreement?.let {
                Text(
                    stringResource(R.string.both_together, it.typicalTogether, it.close, it.pairs),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            HorizontalDivider()
            Line(stringResource(R.string.asleep), durationText(main.minutesAsleep), durationText(other.minutesAsleep))
            Line(stringResource(R.string.steps), "%,d".format(main.steps), "%,d".format(other.steps))
        }
    }
}

@Composable
private fun bpm(value: Int?): String = value?.let { stringResource(R.string.bpm, it) } ?: "–"

@Composable
private fun Line(
    label: String,
    first: String,
    second: String,
) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, Modifier.weight(1.1f))
        Text(first, Modifier.weight(1f), textAlign = TextAlign.End)
        Text(second, Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

@Composable
private fun SecondRing(
    ring: Ring,
    viewModel: CompareViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isAsking by rememberSaveable { mutableStateOf(false) }
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val synced = ring.lastSyncedAt?.let { stringResource(R.string.last_synced, formatTime(it)) } ?: stringResource(R.string.never_synced)
    val battery = ring.batteryPercent?.let { stringResource(R.string.ring_battery, it) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.second_ring),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(listOfNotNull(synced, battery).joinToString(" · "))
            Text(stringResource(R.string.compared_since, formatTime(ring.since ?: 0)), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(viewModel::sync, Modifier.weight(1f), enabled = !isSyncing) {
                    Text(stringResource(if (isSyncing) R.string.syncing else R.string.sync_now))
                }
                OutlinedButton({ scope.launch { context.startActivity(viewModel.shareCsv()) } }, Modifier.weight(1f)) {
                    Text(stringResource(R.string.share_csv_short))
                }
            }
            TextButton({ isAsking = true }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.stop_comparing), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (!isAsking) return
    AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.stop_comparing_title)) },
        text = { Text(stringResource(R.string.stop_comparing_help)) },
        confirmButton = {
            TextButton({
                isAsking = false
                viewModel.stop()
            }) { Text(stringResource(R.string.stop_comparing), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
