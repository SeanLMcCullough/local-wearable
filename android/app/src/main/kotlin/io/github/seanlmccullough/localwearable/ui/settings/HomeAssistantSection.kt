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
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
internal fun HomeAssistantSection(
    state: HomeAssistantState,
    onConnect: (address: String, token: String) -> Unit,
    onDisconnect: () -> Unit,
    energy: @Composable () -> Unit,
) {
    when {
        !state.isLoaded -> {}

        state.address == null -> {
            ConnectForm(state, rememberLocalNetworkAccess(onConnect))
        }

        else -> {
            Connected(state, onDisconnect, energy)
        }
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
private fun ConnectForm(
    state: HomeAssistantState,
    onConnect: (address: String, token: String) -> Unit,
) {
    var address by rememberSaveable { mutableStateOf("") }
    // Not saveable, because Android writes saved state outside the app's storage.
    val token = remember { TextFieldState() }
    val links = LocalUriHandler.current
    val hacs = stringResource(R.string.marketplace_url)
    val downloads = stringResource(R.string.downloads_url)
    Text(stringResource(R.string.home_assistant_help))
    Step(1, R.string.ha_step_1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ links.openUri(hacs) }) { Text(stringResource(R.string.open_marketplace)) }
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
    energy: @Composable () -> Unit,
) {
    Text(stringResource(R.string.connected_to, state.address.orEmpty()))
    state.uploadedAt?.let { Text(stringResource(R.string.last_upload, formatTime(it))) }
    if (state.waiting > 0) Text(pluralStringResource(R.plurals.waiting_to_upload, state.waiting, state.waiting))
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    energy()
    OutlinedButton(onDisconnect) { Text(stringResource(R.string.disconnect)) }
}

/** Off until turned on, because everyone who can log in to Home Assistant can see it. */
@Composable
internal fun EnergySwitch(
    isOn: Boolean,
    hasProfile: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(isOn, enabled = hasProfile || isOn, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.ha_energy), Modifier.weight(1f))
        Switch(isOn, onCheckedChange = null, enabled = hasProfile || isOn)
    }
    Text(
        stringResource(if (hasProfile) R.string.ha_energy_note else R.string.ha_energy_needs_profile),
        style = MaterialTheme.typography.bodySmall,
    )
}
