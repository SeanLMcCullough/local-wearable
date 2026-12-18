package io.github.seanlmccullough.localwearable.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.homeassistant.parseAddress
import io.github.seanlmccullough.localwearable.ui.Step
import io.github.seanlmccullough.localwearable.ui.formatTime

@Composable
fun SettingsRoute(
    ringActions: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(),
) {
    val locationCount by viewModel.locationCount.collectAsStateWithLifecycle()
    val export by viewModel.export.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val homeAssistant by viewModel.homeAssistant.collectAsStateWithLifecycle()
    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section(R.string.profile) {
            profile?.let { ProfileForm(it.profile, viewModel::save) }
        }
        Section(R.string.health_connect) { HealthSection(health, viewModel::refreshHealth) }
        Section(R.string.home_assistant) {
            when {
                !homeAssistant.isLoaded -> Unit
                homeAssistant.address == null -> ConnectForm(homeAssistant, rememberLocalNetworkAccess(viewModel::connect))
                else -> Connected(homeAssistant, viewModel::disconnect)
            }
        }
        Section(R.string.location) { LocationSection() }
        Section(R.string.export_title) { ExportSection(export, profile?.profile != null, locationCount > 0, viewModel::export) }
        Section(R.string.ring, ringActions)
        Section(R.string.help) { HelpTopics() }
    }
}

/**
 * Asks for access to the home network before [connect], which Android 17 needs when the
 * address leads to a device there. Connects either way, because other addresses don't need it.
 */
@Composable
private fun rememberLocalNetworkAccess(connect: (String, String) -> Unit): (String, String) -> Unit {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            pending?.invoke()
            pending = null
        }
    return { address, token ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            pending = { connect(address, token) }
            permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        } else {
            connect(address, token)
        }
    }
}

@Composable
private fun Section(
    title: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
private fun ConnectForm(
    state: HomeAssistantState,
    onConnect: (address: String, token: String) -> Unit,
) {
    var address by rememberSaveable { mutableStateOf("") }
    // Not saveable, because Android writes saved state outside the app's storage.
    val token = remember { TextFieldState() }
    val links = LocalUriHandler.current
    val hacs = stringResource(R.string.hacs_url)
    val downloads = stringResource(R.string.downloads_url)
    Text(stringResource(R.string.home_assistant_help))
    Step(1, R.string.ha_step_1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ links.openUri(hacs) }) { Text(stringResource(R.string.open_hacs)) }
            TextButton({ links.openUri(downloads) }) { Text(stringResource(R.string.open_downloads)) }
        }
    }
    Step(2, R.string.ha_step_2)
    Step(3, R.string.ha_step_3)
    OutlinedTextField(
        value = address,
        onValueChange = { address = it },
        label = { Text(stringResource(R.string.address)) },
        placeholder = { Text(stringResource(R.string.address_example)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    Step(4, R.string.ha_step_4) {
        val validAddress = parseAddress(address, allowHttp = false)
        OutlinedButton({ links.openUri("$validAddress/profile/security") }, enabled = validAddress != null) {
            Text(stringResource(R.string.open_token_page))
        }
    }
    Step(5, R.string.ha_step_5)
    OutlinedSecureTextField(
        state = token,
        label = { Text(stringResource(R.string.access_token)) },
        textObfuscationMode = TextObfuscationMode.Hidden,
        // Screen readers still work, but other apps with accessibility access can't read the token.
        modifier = Modifier.fillMaxWidth().semantics { isSensitiveData = true },
    )
    Text(stringResource(R.string.ha_token_note), style = MaterialTheme.typography.bodySmall)
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(
        onClick = { onConnect(address, token.text.toString()) },
        enabled = !state.isConnecting && address.isNotBlank() && token.text.isNotBlank(),
    ) {
        Text(stringResource(if (state.isConnecting) R.string.connecting else R.string.connect))
    }
}

@Composable
private fun Connected(
    state: HomeAssistantState,
    onDisconnect: () -> Unit,
) {
    Text(stringResource(R.string.connected_to, state.address.orEmpty()))
    state.uploadedAt?.let { Text(stringResource(R.string.last_upload, formatTime(it))) }
    if (state.waiting > 0) Text(pluralStringResource(R.plurals.waiting_to_upload, state.waiting, state.waiting))
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    OutlinedButton(onDisconnect) { Text(stringResource(R.string.disconnect)) }
}
