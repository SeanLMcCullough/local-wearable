package io.github.seanlmccullough.localwearable.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.updates.UpdateState

enum class CheckState {
    IDLE,
    CHECKING,
    CHECKED,
    FAILED,
}

@Composable
internal fun UpdatesSection(
    state: UpdateState,
    check: CheckState,
    download: Intent,
    onTurn: (Boolean) -> Unit,
    onCheck: () -> Unit,
) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Text(stringResource(R.string.version_installed, state.installed))
    if (state.newer != null) {
        Text(stringResource(R.string.update_available, state.newer), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.update_how))
        Button({
            try {
                context.startActivity(download)
            } catch (_: ActivityNotFoundException) {
                // Without a browser there is nowhere to download it.
            }
        }) { Text(stringResource(R.string.open_downloads)) }
    } else if (check == CheckState.CHECKED) {
        Text(stringResource(R.string.up_to_date))
    }
    if (check == CheckState.FAILED) Text(stringResource(R.string.check_failed), color = MaterialTheme.colorScheme.error)
    OutlinedButton(onCheck, enabled = check != CheckState.CHECKING) {
        Text(stringResource(if (check == CheckState.CHECKING) R.string.checking else R.string.check_now))
    }
    Row(
        Modifier.fillMaxWidth().toggleable(state.isOn, role = Role.Switch) { wantsOn ->
            onTurn(wantsOn)
            if (wantsOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.check_daily), Modifier.weight(1f))
        Switch(state.isOn, onCheckedChange = null)
    }
    Text(stringResource(R.string.check_note), style = MaterialTheme.typography.bodySmall)
}
