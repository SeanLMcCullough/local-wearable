package io.github.seanlmccullough.localwearable.ui.recording

import android.Manifest
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.recording.Activity
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.RecordingKind
import io.github.seanlmccullough.localwearable.ui.durationText
import io.github.seanlmccullough.localwearable.ui.formatTime
import io.github.seanlmccullough.localwearable.ui.settings.Choice
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** A screen about recordings. */
sealed interface RecordingPage {
    data object List : RecordingPage

    data object NewSleep : RecordingPage

    data object NewExercise : RecordingPage

    data class Report(
        val id: Long,
    ) : RecordingPage

    companion object {
        /** As a number, which survives the app being ended in the background. */
        fun toSaved(page: RecordingPage?): Long =
            when (page) {
                null -> -1
                List -> -2
                NewSleep -> -3
                NewExercise -> -4
                is Report -> page.id
            }

        fun fromSaved(saved: Long): RecordingPage? =
            when (saved) {
                -1L -> null
                -2L -> List
                -3L -> NewSleep
                -4L -> NewExercise
                else -> Report(saved)
            }
    }
}

@Composable
internal fun RecordingRoute(
    page: RecordingPage,
    onOpen: (RecordingPage?) -> Unit,
    ring: Ring?,
    viewModel: RecordingViewModel,
    modifier: Modifier = Modifier,
) {
    val back = if (page == RecordingPage.List) null else RecordingPage.List
    BackHandler { onOpen(back) }
    key(page) {
        Column(
            modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton({ onOpen(back) }) {
                Text(stringResource(if (back == null) R.string.back_to_today else R.string.back_to_recordings))
            }
            when (page) {
                RecordingPage.List -> RecordingList(viewModel, onOpen)
                RecordingPage.NewSleep -> NewSleep(viewModel, ring, onStarted = { onOpen(null) })
                RecordingPage.NewExercise -> NewExercise(viewModel, onStarted = { onOpen(null) })
                is RecordingPage.Report -> Report(page.id, viewModel, onDeleted = { onOpen(RecordingPage.List) })
            }
        }
    }
}

@Composable
private fun Report(
    id: Long,
    viewModel: RecordingViewModel,
    onDeleted: () -> Unit,
) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    when (all.find { it.id == id }?.kind) {
        null -> Text(stringResource(R.string.loading))
        RecordingKind.SLEEP -> SleepReportScreen(id, viewModel, onDeleted)
        RecordingKind.EXERCISE -> ExerciseReportScreen(id, viewModel, onDeleted)
    }
}

@Composable
internal fun PageTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun RecordingList(
    viewModel: RecordingViewModel,
    onOpen: (RecordingPage) -> Unit,
) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val finished = all.filter { it.endedAt != null }
    PageTitle(stringResource(R.string.recordings))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sleep_recording), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.sleep_recording_short))
            Button({ onOpen(RecordingPage.NewSleep) }, enabled = all.size == finished.size) { Text(stringResource(R.string.set_up)) }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.exercise), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.exercise_short))
            Button({ onOpen(RecordingPage.NewExercise) }, enabled = all.size == finished.size) {
                Text(stringResource(R.string.choose_exercise))
            }
        }
    }
    if (finished.isEmpty()) return
    Text(
        stringResource(R.string.past_recordings),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 8.dp).semantics { heading() },
    )
    Card(Modifier.fillMaxWidth()) {
        finished.forEachIndexed { i, recording ->
            if (i > 0) HorizontalDivider()
            PastRecording(recording) { onOpen(RecordingPage.Report(recording.id)) }
        }
    }
}

@Composable
private fun PastRecording(
    recording: Recording,
    onOpen: () -> Unit,
) {
    val length = (((recording.endedAt ?: recording.plannedUntil) - recording.startedAt) / 60).toInt()
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(16.dp)) {
        val title = if (recording.kind == RecordingKind.SLEEP) R.string.sleep_recording else Activity.of(recording.activity).title
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.recorded, formatTime(recording.startedAt), durationText(length)))
    }
}

private const val SHORTEST_HOURS = 1f
private const val LONGEST_HOURS = 10f
private const val LOW_BATTERY = 60

@Composable
private fun NewSleep(
    viewModel: RecordingViewModel,
    ring: Ring?,
    onStarted: () -> Unit,
) {
    val slider =
        rememberSliderState(
            value = 8f,
            trackRange = SHORTEST_HOURS..LONGEST_HOURS,
            steps = ((LONGEST_HOURS - SHORTEST_HOURS) * 2).roundToInt() - 1,
        )
    var oxygenMinutes by rememberSaveable { mutableIntStateOf(2) }
    val now = rememberNow()
    val length = (slider.value * 2).roundToInt() * 30
    val lengthText = durationText(length)

    PageTitle(stringResource(R.string.sleep_recording))
    Text(stringResource(R.string.sleep_recording_about))
    Text(stringResource(R.string.sleep_recording_untested), color = MaterialTheme.colorScheme.error)

    Text(stringResource(R.string.length), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.length_until, lengthText, clockText(now + length * 60L)))
    Slider(slider, onValueChange = { slider.value = it }, modifier = Modifier.semantics { contentDescription = lengthText })

    Text(stringResource(R.string.blood_oxygen), style = MaterialTheme.typography.titleMedium)
    Choice(
        listOf(1 to R.string.every_minute, 2 to R.string.every_2_minutes, 5 to R.string.every_5_minutes, 0 to R.string.never),
        oxygenMinutes,
    ) { oxygenMinutes = it }
    Text(stringResource(R.string.oxygen_help), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.before_bed), style = MaterialTheme.typography.titleMedium)
    val battery = ring?.batteryPercent
    Text(
        if (battery != null && battery < LOW_BATTERY) {
            stringResource(R.string.check_ring_battery_low, battery)
        } else {
            stringResource(R.string.check_ring_battery, battery?.let { stringResource(R.string.percent, it) } ?: "?")
        },
        color = if (battery != null && battery < LOW_BATTERY) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    val isCharging = LocalContext.current.getSystemService(BatteryManager::class.java).isCharging
    Text(stringResource(if (isCharging) R.string.check_phone_charging else R.string.check_phone_not_charging))
    Text(stringResource(R.string.check_close))
    NotMedicalAdvice()
    StartButton {
        viewModel.start(RecordingKind.SLEEP, length.minutes, oxygenMinutes.takeIf { it > 0 }?.minutes)
        onStarted()
    }
}

private fun clockText(at: Long): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()))

/** Always in full, because the risk is that someone takes a quiet night as a clean bill of health. */
@Composable
internal fun NotMedicalAdvice() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.not_medical_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.not_medical))
        }
    }
}

/** Asks for what a recording needs before starting it. */
@Composable
internal fun StartButton(onStart: () -> Unit) {
    val context = LocalContext.current
    var isRefused by rememberSaveable { mutableStateOf(false) }
    val needed = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

    fun isAllowed() = needed.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val permissions =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            // Without notifications it still works, but can't be stopped from outside the app.
            if (isAllowed()) onStart() else isRefused = true
        }
    Button(
        {
            isRefused = false
            val wanted =
                if (Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.TIRAMISU
                ) {
                    needed + Manifest.permission.POST_NOTIFICATIONS
                } else {
                    needed
                }
            permissions.launch(wanted.toTypedArray())
        },
        Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.start_recording)) }
    if (isRefused) Text(stringResource(R.string.need_permission), color = MaterialTheme.colorScheme.error)
}
