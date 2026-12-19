package io.github.seanlmccullough.localwearable.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.export.DateRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

sealed interface ExportState {
    data object Idle : ExportState

    data object Running : ExportState

    data class Done(
        val readings: Int,
    ) : ExportState

    data object Failed : ExportState
}

sealed interface ImportState {
    data object Idle : ImportState

    data object Running : ImportState

    /** @param found how many the file held, including those already here */
    data class Done(
        val added: Int,
        val found: Int,
    ) : ImportState

    data object NotAnExport : ImportState

    data object Failed : ImportState
}

/** For moving to a new phone, or getting back readings that were removed. */
@Composable
internal fun ImportSection(
    state: ImportState,
    onImport: (Uri) -> Unit,
) {
    // Some file apps don't know the type of a ZIP, so any file can be chosen and is then checked.
    val chooseFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> file?.let(onImport) }
    Text(stringResource(R.string.import_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    Text(stringResource(R.string.import_help))
    OutlinedButton({ chooseFile.launch(arrayOf("*/*")) }, enabled = state != ImportState.Running) {
        Text(stringResource(if (state == ImportState.Running) R.string.importing else R.string.choose_export))
    }
    when (state) {
        is ImportState.Done -> Text(stringResource(R.string.imported, state.added, state.found - state.added))
        ImportState.NotAnExport -> Text(stringResource(R.string.import_wrong_file), color = MaterialTheme.colorScheme.error)
        ImportState.Failed -> Text(stringResource(R.string.import_failed), color = MaterialTheme.colorScheme.error)
        ImportState.Idle, ImportState.Running -> Unit
    }
}

@Composable
internal fun ExportSection(
    state: ExportState,
    hasProfile: Boolean,
    hasLocation: Boolean,
    onExport: (file: Uri, dates: DateRange?, includeEnergy: Boolean, includeLocation: Boolean) -> Unit,
) {
    var firstDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var isChoosingDates by rememberSaveable { mutableStateOf(false) }
    var includeEnergy by rememberSaveable { mutableStateOf(false) }
    var includeLocation by rememberSaveable { mutableStateOf(false) }
    val dates = firstDay?.let { first -> DateRange(LocalDate.ofEpochDay(first), LocalDate.ofEpochDay(lastDay ?: first)) }
    val createFile =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { file ->
            if (file != null) onExport(file, dates, includeEnergy && hasProfile, includeLocation && hasLocation)
        }

    Text(stringResource(R.string.export_help))
    Choice(listOf(false to R.string.all_time, true to R.string.choose_dates), dates != null) { wantsDates ->
        if (wantsDates) {
            isChoosingDates = true
        } else {
            firstDay = null
            lastDay = null
        }
    }
    dates?.let {
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        Text(stringResource(R.string.date_range, it.first.format(format), it.last.format(format)))
    }
    if (hasProfile) Tick(R.string.include_energy, includeEnergy) { includeEnergy = it }
    if (hasLocation) {
        Tick(R.string.include_location, includeLocation) { includeLocation = it }
        if (includeLocation) Text(stringResource(R.string.include_location_warning), style = MaterialTheme.typography.bodySmall)
    }
    Button({ createFile.launch("local-wearable-${LocalDate.now()}.zip") }, enabled = state != ExportState.Running) {
        Text(stringResource(if (state == ExportState.Running) R.string.exporting else R.string.export))
    }
    when (state) {
        is ExportState.Done -> Text(pluralStringResource(R.plurals.exported, state.readings, state.readings))
        ExportState.Failed -> Text(stringResource(R.string.export_failed), color = MaterialTheme.colorScheme.error)
        ExportState.Idle, ExportState.Running -> Unit
    }
    if (isChoosingDates) {
        DatesDialog(
            onChoose = { first, last ->
                firstDay = first
                lastDay = last
                isChoosingDates = false
            },
            onCancel = { isChoosingDates = false },
        )
    }
}

@Composable
private fun Tick(
    label: Int,
    isTicked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(isTicked, role = Role.Checkbox, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(isTicked, onCheckedChange = null)
        Text(stringResource(label))
    }
}

/** Days are passed as epoch days, which the picker reports as midnight UTC whatever the time zone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesDialog(
    onChoose: (first: Long, last: Long) -> Unit,
    onCancel: () -> Unit,
) {
    val picker = rememberDateRangePickerState()
    val first = picker.selectedStartDateMillis?.toEpochDay()
    DatePickerDialog(
        onDismissRequest = onCancel,
        confirmButton = {
            TextButton({ first?.let { onChoose(it, picker.selectedEndDateMillis?.toEpochDay() ?: it) } }, enabled = first != null) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    ) {
        DateRangePicker(picker, Modifier.height(480.dp))
    }
}

private fun Long.toEpochDay() =
    Instant
        .ofEpochMilli(this)
        .atOffset(ZoneOffset.UTC)
        .toLocalDate()
        .toEpochDay()
