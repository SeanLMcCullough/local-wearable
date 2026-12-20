package io.github.seanlmccullough.localwearable.ui.recording

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.Sample
import io.github.seanlmccullough.localwearable.recording.SleepReport
import io.github.seanlmccullough.localwearable.ui.durationText
import io.github.seanlmccullough.localwearable.ui.formatTime
import io.github.seanlmccullough.localwearable.ui.history.Axis
import io.github.seanlmccullough.localwearable.ui.history.ChartCard
import io.github.seanlmccullough.localwearable.ui.history.ChartLabel
import io.github.seanlmccullough.localwearable.ui.history.ChartType
import io.github.seanlmccullough.localwearable.ui.history.Mark
import io.github.seanlmccullough.localwearable.ui.history.SleepChart
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/** A recording with less than this is too patchy to summarise without saying so first. */
private const val MOSTLY_COMPLETE = 80

@Composable
internal fun SleepReportScreen(
    id: Long,
    viewModel: RecordingViewModel,
    onDeleted: () -> Unit,
) {
    val loaded by remember(id) { viewModel.sleepReport(id) }.collectAsStateWithLifecycle(null)
    val (recording, report, night, earlier) = loaded ?: return Text(stringResource(R.string.loading))
    val span = recording.span

    PageTitle(stringResource(R.string.sleep_recording))
    Text(span.title(), style = MaterialTheme.typography.titleMedium)
    NotMedicalAdvice()
    Completeness(recording, report)
    OxygenCard(report, span)
    RecordedHeartRate(report, span)
    if (night == null) {
        Section(R.string.sleep) { Text(stringResource(R.string.stages_later)) }
    } else {
        SleepChart(night, ZoneId.systemDefault(), span)
    }
    Note(recording, R.string.note_help, viewModel::setNote)
    if (earlier.isNotEmpty()) Earlier(earlier)
    Sharing({ viewModel.sharePdf(checkNotNull(loaded)) }, { viewModel.shareCsv(recording) })
    DeleteRecording {
        viewModel.delete(id)
        onDeleted()
    }
}

/** Starts with the day it began, because a night belongs to two. */
internal fun TimeSpan.title(): String {
    val zone = ZoneId.systemDefault()
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withZone(zone)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone)
    val (start, end) = Instant.ofEpochSecond(from) to Instant.ofEpochSecond(until)
    return "${date.format(start)}, ${time.format(start)} – ${time.format(end)}"
}

internal val Recording.span get() = TimeSpan(startedAt, maxOf(endedAt ?: plannedUntil, startedAt + 60))

@Composable
internal fun Section(
    title: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

/** First, because everything below depends on it. */
@Composable
private fun Completeness(
    recording: Recording,
    report: SleepReport,
) = Section(R.string.how_complete) {
    val length = ((recording.span.until - recording.startedAt) / 60).toInt()
    Text(stringResource(R.string.percent, report.complete), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.complete_of, durationText(length)))
    if (report.longestGap > 0) Text(stringResource(R.string.longest_gap, durationText(report.longestGap)))
    if (report.ringHeartRate.isNotEmpty()) {
        Text(pluralStringResource(R.plurals.filled_by_ring, report.ringHeartRate.size, report.ringHeartRate.size))
    }
    if (recording.drops > 0) Text(pluralStringResource(R.plurals.times_lost, recording.drops, recording.drops))
    if (recording.missedOxygen > 0) {
        Text(pluralStringResource(R.plurals.missed_oxygen, recording.missedOxygen, recording.missedOxygen))
    }
    val (start, end) = recording.batteryAtStart to recording.batteryAtEnd
    if (start != null && end != null) Text(stringResource(R.string.battery_used, start, end))
    if (report.complete < MOSTLY_COMPLETE) Text(stringResource(R.string.patchy), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun OxygenCard(
    report: SleepReport,
    span: TimeSpan,
) {
    val summary = report.oxygenSummary
    val resources = LocalResources.current
    val groups =
        remember(report) {
            // One group each, so they are drawn as dots. A line would suggest we know what happened in between.
            report.oxygen.map { listOf(mark(it, span, resources.getString(R.string.percent, it.value))) }
        }
    ChartCard(
        title = stringResource(R.string.blood_oxygen),
        summary =
            summary?.let { stringResource(R.string.oxygen_summary, it.typical, it.lowest) } ?: stringResource(R.string.no_data),
        type = ChartType.LINE,
        groups = groups,
        axis = summary?.let { Axis.percent(it.lowest) },
        slots = 1,
        labels = hourLabels(span),
        note = stringResource(R.string.oxygen_note),
        shaded = shaded(report, span),
    )
    if (summary == null) return
    Section(R.string.oxygen_levels) {
        val shares = summary.shares
        for ((label, share) in listOf(
            R.string.level_95 to shares.from95,
            R.string.level_90 to shares.from90,
            R.string.level_below to shares.below90,
        )) {
            Text(stringResource(R.string.level_share, stringResource(label), share * 100))
        }
        Text(pluralStringResource(R.plurals.from_readings, summary.count, summary.count), style = MaterialTheme.typography.bodySmall)
        summary.lowestTwice?.let { Text(stringResource(R.string.lowest_twice, it)) }
    }
}

@Composable
internal fun RecordedHeartRate(
    report: SleepReport,
    span: TimeSpan,
) {
    val summary = report.heartRateSummary
    val resources = LocalResources.current
    val groups =
        remember(report) {
            listOf(
                report.heartRateByMinute.map { mark(it, span, resources.getString(R.string.bpm, it.value)) },
                report.ringHeartRate.map { mark(it, span, resources.getString(R.string.bpm_ring_log, it.value)) },
            )
        }
    val trend =
        remember(report) {
            val runs = mutableListOf<MutableList<Sample>>()
            for (minute in report.heartRateByMinute.filter { it.at !in report.doubtfulMinutes }) {
                if (runs.isEmpty() || minute.at - runs.last().last().at > 180) runs += mutableListOf<Sample>()
                runs.last() += minute
            }
            runs.map { run -> run.map { mark(it, span, text = "") } }
        }
    ChartCard(
        title = stringResource(R.string.heart_rate),
        summary =
            summary?.let { stringResource(R.string.night_heart_rate, it.typical, it.lowest) } ?: stringResource(R.string.no_data),
        type = ChartType.LINE,
        groups = groups,
        axis =
            summary?.let {
                val all = (report.heartRateByMinute + report.ringHeartRate).map { s -> s.value }
                Axis.around(all.min(), all.max())
            },
        slots = 1,
        labels = hourLabels(span),
        note =
            summary?.let {
                listOfNotNull(
                    stringResource(R.string.minute_note),
                    if (report.ringHeartRate.isEmpty()) null else stringResource(R.string.ring_log_note),
                    pluralStringResource(R.plurals.rises, it.rises, it.rises),
                    if (it.doubtful > 0) stringResource(R.string.doubtful_note, it.doubtful) else null,
                ).joinToString(" ")
            },
        trend = trend,
        shaded = shaded(report, span),
    )
}

internal fun mark(
    sample: Sample,
    span: TimeSpan,
    text: String,
) = Mark((sample.at - span.from).toFloat() / (span.until - span.from), sample.value, "$text, ${formatTime(sample.at)}")

private fun shaded(
    report: SleepReport,
    span: TimeSpan,
) = report.gaps.map {
    val length = (span.until - span.from).toFloat()
    (it.from - span.from) / length..(it.until - span.from) / length
}

/** On the hour, and far enough apart to read. */
@Composable
internal fun hourLabels(span: TimeSpan): List<ChartLabel> {
    val zone = ZoneId.systemDefault()
    return remember(span) {
        val format = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val minutes = (span.until - span.from) / 60
        if (minutes < 90) {
            return@remember listOf(span.from to 0f, span.until to 1f).map { (at, x) ->
                ChartLabel(x, Instant.ofEpochSecond(at).atZone(zone).format(format))
            }
        }
        val every = (minutes / 60 / 4 + 1).toInt()
        val first: ZonedDateTime =
            Instant
                .ofEpochSecond(span.from)
                .atZone(zone)
                .truncatedTo(ChronoUnit.HOURS)
                .plusHours(1)
        generateSequence(first) { it.plusHours(every.toLong()) }
            .takeWhile { it.toEpochSecond() < span.until }
            .map { ChartLabel((it.toEpochSecond() - span.from).toFloat() / (span.until - span.from), it.format(format)) }
            .toList()
    }
}

@Composable
internal fun Note(
    recording: Recording,
    hint: Int,
    onChange: (Long, String) -> Unit,
) {
    var note by rememberSaveable(recording.id) { mutableStateOf(recording.note) }
    OutlinedTextField(
        value = note,
        onValueChange = {
            note = it.take(1000)
            onChange(recording.id, note)
        },
        label = { Text(stringResource(R.string.note)) },
        supportingText = { Text(stringResource(hint)) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Against the same person's other nights, never against anyone else's. */
@Composable
private fun Earlier(earlier: List<Pair<Recording, SleepReport>>) =
    Section(R.string.earlier_recordings) {
        for ((recording, report) in earlier) {
            val oxygen = report.oxygenSummary?.let { stringResource(R.string.percent, it.typical) }
            val heartRate = report.heartRateSummary?.let { stringResource(R.string.bpm, it.typical) }
            Text(
                listOfNotNull(formatTime(recording.startedAt), oxygen, heartRate, stringResource(R.string.complete_short, report.complete))
                    .joinToString(" · "),
            )
        }
    }

@Composable
internal fun Sharing(
    pdf: (suspend () -> Intent)?,
    csv: suspend () -> Intent,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }

    fun share(make: suspend () -> Intent) {
        isBusy = true
        scope.launch {
            context.startActivity(make())
            isBusy = false
        }
    }
    if (pdf != null) Button({ share(pdf) }, enabled = !isBusy) { Text(stringResource(R.string.share_pdf)) }
    OutlinedButton({ share(csv) }, enabled = !isBusy) { Text(stringResource(R.string.share_csv)) }
}

@Composable
internal fun DeleteRecording(onDelete: () -> Unit) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    TextButton({ isAsking = true }) { Text(stringResource(R.string.delete_recording), color = MaterialTheme.colorScheme.error) }
    if (!isAsking) return
    AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.delete_recording_title)) },
        text = { Text(stringResource(R.string.delete_recording_help)) },
        confirmButton = {
            TextButton({
                isAsking = false
                onDelete()
            }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
