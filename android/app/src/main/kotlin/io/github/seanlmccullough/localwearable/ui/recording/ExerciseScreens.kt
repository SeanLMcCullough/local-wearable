package io.github.seanlmccullough.localwearable.ui.recording

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.recording.Activity
import io.github.seanlmccullough.localwearable.recording.Effort
import io.github.seanlmccullough.localwearable.recording.ExerciseReport
import io.github.seanlmccullough.localwearable.recording.Sample
import io.github.seanlmccullough.localwearable.ui.amountText
import io.github.seanlmccullough.localwearable.ui.history.Axis
import io.github.seanlmccullough.localwearable.ui.history.ChartCard
import io.github.seanlmccullough.localwearable.ui.history.ChartType
import io.github.seanlmccullough.localwearable.ui.settings.Choice
import kotlin.time.Duration.Companion.hours

/** Long enough for nearly anything, and short enough that forgetting to stop doesn't drain the ring. */
private val LONGEST = 4.hours

@Composable
internal fun NewExercise(
    viewModel: RecordingViewModel,
    onStarted: () -> Unit,
) {
    var activity by rememberSaveable { mutableStateOf(Activity.WALK) }
    PageTitle(stringResource(R.string.exercise))
    Text(stringResource(R.string.exercise_about))
    Text(stringResource(R.string.exercise_untested), color = MaterialTheme.colorScheme.error)
    Choice(Activity.entries.map { it to it.title }, activity) { activity = it }
    Text(stringResource(R.string.exercise_tips), style = MaterialTheme.typography.bodyMedium)
    StartButton {
        viewModel.startExercise(activity, LONGEST)
        onStarted()
    }
}

@Composable
internal fun ExerciseReportScreen(
    id: Long,
    viewModel: RecordingViewModel,
    onDeleted: () -> Unit,
) {
    val loaded by remember(id) { viewModel.exerciseReport(id) }.collectAsStateWithLifecycle(null)
    val (recording, report, steps, energy) = loaded ?: return Text(stringResource(R.string.loading))
    PageTitle(stringResource(Activity.of(recording.activity).title))
    Text(report.span.title(), style = MaterialTheme.typography.titleMedium)
    Section(R.string.summary) {
        Text(clockLength(report.span.until - report.span.from), style = MaterialTheme.typography.headlineMedium)
        if (report.average != null && report.highest != null) {
            Text(stringResource(R.string.exercise_heart_rate, report.average, report.highest))
        }
        Text(if (steps == null) stringResource(R.string.steps_later) else stringResource(R.string.exercise_steps, steps))
        if (energy == null) {
            Text(stringResource(R.string.energy_needs_profile), style = MaterialTheme.typography.bodySmall)
        } else {
            val amount = stringResource(energy.first.amountText, energy.second)
            Text(stringResource(R.string.exercise_energy, amount))
            Text(stringResource(R.string.exercise_energy_note), style = MaterialTheme.typography.bodySmall)
        }
        if (report.complete < MOSTLY_COMPLETE) {
            Text(stringResource(R.string.exercise_patchy, report.complete), color = MaterialTheme.colorScheme.error)
        }
    }
    ExerciseHeartRate(report)
    report.efforts?.let { Efforts(it) }
    Note(recording, R.string.exercise_note_help, viewModel::setNote)
    Sharing(pdf = null, csv = { viewModel.shareCsv(recording) })
    DeleteRecording {
        viewModel.delete(id)
        onDeleted()
    }
}

private const val MOSTLY_COMPLETE = 80

@Composable
private fun ExerciseHeartRate(report: ExerciseReport) {
    val resources = LocalResources.current
    val length = (report.span.until - report.span.from).toFloat()
    val groups =
        remember(report) {
            report.heartRate
                .fold(mutableListOf<MutableList<Sample>>()) { runs, sample ->
                    if (runs.isEmpty() || sample.at - runs.last().last().at > 30) runs += mutableListOf<Sample>()
                    runs.last() += sample
                    runs
                }.map { run -> run.map { mark(it, report.span, resources.getString(R.string.bpm, it.value)) } } +
                // On their own, so they are dots.
                report.ringHeartRate.map { listOf(mark(it, report.span, resources.getString(R.string.bpm_ring_log, it.value))) }
        }
    ChartCard(
        title = stringResource(R.string.heart_rate),
        summary =
            if (report.average != null && report.highest != null) {
                stringResource(R.string.exercise_heart_rate, report.average, report.highest)
            } else {
                stringResource(R.string.no_data)
            },
        type = ChartType.LINE,
        groups = groups,
        axis =
            report.highest?.let { _ ->
                val all = (report.heartRate + report.ringHeartRate).map { it.value }
                Axis.around(all.min(), all.max())
            },
        slots = 1,
        labels = hourLabels(report.span),
        note =
            listOfNotNull(
                stringResource(R.string.exercise_chart_note),
                if (report.ringHeartRate.isEmpty()) null else stringResource(R.string.ring_log_note),
            ).joinToString(" "),
        shaded = report.gaps.map { (it.from - report.span.from) / length..(it.until - report.span.from) / length },
    )
}

/** Each level on its own row with its name and time, so nothing depends on colour. */
@Composable
private fun Efforts(efforts: Map<Effort, Int>) =
    Section(R.string.efforts) {
        val most = efforts.values.max().coerceAtLeast(1)
        for ((effort, seconds) in efforts.entries.reversed()) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(stringResource(effort.title), Modifier.weight(1f))
                Text(clockLength(seconds.toLong()))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(Modifier.fillMaxWidth(seconds.toFloat() / most).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        }
        Text(stringResource(R.string.efforts_note), style = MaterialTheme.typography.bodySmall)
    }

/** Minutes and seconds, with hours when there are any. */
internal fun clockLength(seconds: Long): String =
    if (seconds <
        3600
    ) {
        "%d:%02d".format(seconds / 60, seconds % 60)
    } else {
        "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    }

internal val Activity.title: Int
    get() =
        when (this) {
            Activity.WALK -> R.string.activity_walk
            Activity.RUN -> R.string.activity_run
            Activity.RIDE -> R.string.activity_ride
            Activity.WEIGHTS -> R.string.activity_weights
            Activity.OTHER -> R.string.activity_other
        }

internal val Effort.title: Int
    get() =
        when (this) {
            Effort.RESTING -> R.string.effort_resting
            Effort.LIGHT -> R.string.effort_light
            Effort.MODERATE -> R.string.effort_moderate
            Effort.BRISK -> R.string.effort_brisk
            Effort.HARD -> R.string.effort_hard
            Effort.MAXIMUM -> R.string.effort_maximum
        }
