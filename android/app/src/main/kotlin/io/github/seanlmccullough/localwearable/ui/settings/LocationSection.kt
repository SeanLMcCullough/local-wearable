package io.github.seanlmccullough.localwearable.ui.settings

import android.Manifest
import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.location.LocationSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LocationViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val location = (application as WearableApp).location
    val settings = location.settings
    val count = location.count.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun hasPermission() = location.hasPermission()

    fun change(settings: LocationSettings) {
        viewModelScope.launch { location.change(settings) }
    }

    fun deleteEverything() {
        viewModelScope.launch { location.deleteEverything() }
    }
}

/** The steps between switching on and recording, because Android asks for each permission separately. */
private enum class Asking {
    EXPLAIN,
    ALL_THE_TIME,
    DELETE,
}

@Composable
internal fun LocationSection(viewModel: LocationViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val count by viewModel.count.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    // Can change in Android's settings, so checked again on every visit.
    var hasPermission by rememberSaveable { mutableStateOf(viewModel.hasPermission()) }
    LifecycleResumeEffect(Unit) {
        hasPermission = viewModel.hasPermission()
        onPauseOrDispose {}
    }

    fun turnOn() {
        hasPermission = viewModel.hasPermission()
        problem = if (hasPermission) null else R.string.location_needs_all_the_time
        if (hasPermission) viewModel.change(settings.copy(isOn = true))
    }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }
    val precise =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            when {
                granted[Manifest.permission.ACCESS_FINE_LOCATION] != true -> problem = R.string.location_needs_precise
                viewModel.hasPermission() -> turnOn()
                else -> asking = Asking.ALL_THE_TIME
            }
        }

    Text(stringResource(R.string.location_help))
    Row(
        Modifier.fillMaxWidth().toggleable(settings.isOn, role = Role.Switch) { wantsOn ->
            problem = null
            if (wantsOn) asking = Asking.EXPLAIN else viewModel.change(settings.copy(isOn = false))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.save_location), Modifier.weight(1f))
        Switch(settings.isOn, onCheckedChange = null)
    }
    if (settings.isOn && !hasPermission) {
        Text(stringResource(R.string.location_paused), color = MaterialTheme.colorScheme.error)
        OutlinedButton({ asking = Asking.EXPLAIN }) { Text(stringResource(R.string.fix)) }
    }
    problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    if (settings.isOn || count > 0) {
        Text(stringResource(R.string.keep_for), style = MaterialTheme.typography.labelLarge)
        Choice(
            listOf(30 to R.string.days_30, 90 to R.string.days_90, FOREVER to R.string.until_deleted),
            settings.keepDays ?: FOREVER,
        ) { viewModel.change(settings.copy(keepDays = it.takeIf { days -> days != FOREVER })) }
        Text(pluralStringResource(R.plurals.location_points, count, count))
    }
    if (count > 0) {
        TextButton({ asking = Asking.DELETE }) {
            Text(stringResource(R.string.delete_locations), color = MaterialTheme.colorScheme.error)
        }
    }

    val close = { asking = null }
    when (asking) {
        Asking.EXPLAIN -> {
            Confirm(R.string.location_explain_title, R.string.location_explain, R.string.continue_, close) {
                precise.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }

        Asking.ALL_THE_TIME -> {
            Confirm(R.string.location_all_the_time_title, R.string.location_all_the_time, R.string.continue_, close) {
                background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }

        Asking.DELETE -> {
            Confirm(R.string.delete_locations_title, R.string.delete_locations_help, R.string.delete, close) {
                viewModel.deleteEverything()
            }
        }

        null -> {}
    }
}

private const val FOREVER = -1

@Composable
private fun Confirm(
    title: Int,
    text: Int,
    confirm: Int,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            TextButton({
                onClose()
                onConfirm()
            }) { Text(stringResource(confirm)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
