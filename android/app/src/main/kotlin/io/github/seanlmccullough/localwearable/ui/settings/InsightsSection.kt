package io.github.seanlmccullough.localwearable.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R

@Composable
internal fun InsightsSection(
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
    notifies: Boolean,
    onNotifiesChange: (Boolean) -> Unit,
    reminds: Boolean,
    onRemindsChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Text(stringResource(R.string.insights_about))
    Toggle(R.string.insights_show, isOn, onChange)
    if (isOn) {
        Toggle(R.string.insights_notify, notifies) { wantsOn ->
            onNotifiesChange(wantsOn)
            val needsAsking =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (wantsOn && needsAsking) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Toggle(R.string.check_in_remind, reminds) { wantsOn ->
            onRemindsChange(wantsOn)
            val needsAsking =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (wantsOn && needsAsking) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Text(
            stringResource(R.string.insights_notify_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Text(
        stringResource(R.string.insights_not_medical),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Toggle(
    title: Int,
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(title), Modifier.weight(1f))
        Switch(isOn, onCheckedChange = null)
    }
}
