package io.github.seanlmccullough.localwearable.ui.recording

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.recording.Activity
import io.github.seanlmccullough.localwearable.recording.Effort
import io.github.seanlmccullough.localwearable.recording.Live
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.RecordingKind
import io.github.seanlmccullough.localwearable.ui.durationText
import io.github.seanlmccullough.localwearable.ui.formatTime
import kotlinx.coroutines.delay

/** Seconds. Blood oxygen readings can pause heart rate for longer, but by then a new one is due. */
private const val STALE_AFTER = 30

/** On the Today tab: what is being recorded, or the way to start. */
@Composable
internal fun RecordingCard(
    viewModel: RecordingViewModel,
    onOpen: (RecordingPage) -> Unit,
) {
    val running by viewModel.running.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val recording = running
    if (recording != null) {
        val maximum by viewModel.maximumHeartRate.collectAsStateWithLifecycle()
        RunningCard(recording, live, maximum, viewModel::stop)
        return
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.record),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.semantics { heading() },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, page) in listOf(
                    R.string.exercise to RecordingPage.NewExercise,
                    R.string.sleep to RecordingPage.NewSleep,
                    R.string.past to RecordingPage.List,
                )) {
                    OutlinedButton({ onOpen(page) }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(stringResource(label), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningCard(
    recording: Recording,
    live: Live?,
    maximumHeartRate: Int?,
    onStop: () -> Unit,
) {
    val now = rememberNow()
    val isExercise = recording.kind == RecordingKind.EXERCISE
    var isAsking by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (isExercise) Activity.of(recording.activity).title else R.string.recording_sleep),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (isExercise) {
                Text(clockLength((now - recording.startedAt).coerceAtLeast(0)), style = MaterialTheme.typography.displaySmall)
            } else {
                val left = ((recording.plannedUntil - now).coerceAtLeast(0) / 60).toInt()
                Text(stringResource(R.string.time_left, durationText(left)), style = MaterialTheme.typography.headlineSmall)
            }
            Text(stringResource(if (live?.isConnected == true) R.string.ring_connected else R.string.ring_searching))
            // An old value would look current, and in exercise that matters.
            live?.heartRate?.takeIf { now - it.at <= STALE_AFTER }?.let {
                if (isExercise) {
                    Text(stringResource(R.string.bpm, it.value), style = MaterialTheme.typography.displaySmall)
                    maximumHeartRate?.let { maximum -> Text(stringResource(Effort.of(it.value, maximum).title)) }
                } else {
                    Text(stringResource(R.string.live_heart_rate, it.value))
                }
            }
            live?.oxygen?.let { Text(stringResource(R.string.live_oxygen, it.value, formatTime(it.at))) }
            Text(stringResource(R.string.recording_no_sync), style = MaterialTheme.typography.bodySmall)
            Button({ isAsking = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.stop_recording)) }
        }
    }
    if (isAsking) {
        AlertDialog(
            onDismissRequest = { isAsking = false },
            title = { Text(stringResource(R.string.stop_title)) },
            text = { Text(stringResource(R.string.stop_help)) },
            confirmButton = {
                TextButton({
                    isAsking = false
                    onStop()
                }) { Text(stringResource(R.string.stop)) }
            },
            dismissButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.keep_recording)) } },
        )
    }
}

/** The time in epoch seconds, kept up to date while it can be seen. */
@Composable
internal fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis() / 1000
                delay(1000)
            }
        }
    }
    return now
}
