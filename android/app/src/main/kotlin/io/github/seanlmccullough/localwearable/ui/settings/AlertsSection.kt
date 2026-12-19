package io.github.seanlmccullough.localwearable.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.alerts.Alert
import io.github.seanlmccullough.localwearable.alerts.AlertSettings
import io.github.seanlmccullough.localwearable.alerts.title

private val STEP_GOALS = listOf(5_000, 8_000, 10_000, 12_000)

@Composable
internal fun AlertsSection(
    settings: AlertSettings,
    areAllowed: () -> Boolean,
    onChange: (AlertSettings) -> Unit,
) {
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(areAllowed()) }
    LifecycleResumeEffect(Unit) {
        isAllowed = areAllowed()
        onPauseOrDispose {}
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed = areAllowed() }

    Text(stringResource(R.string.alerts_help))
    if (settings.on.isNotEmpty() && !isAllowed) {
        Text(stringResource(R.string.alerts_blocked), color = MaterialTheme.colorScheme.error)
        OutlinedButton({
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }) { Text(stringResource(R.string.fix)) }
    }
    for (alert in Alert.entries) {
        val isOn = alert in settings.on
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(isOn, role = Role.Switch) { wantsOn ->
                    onChange(settings.copy(on = if (wantsOn) settings.on + alert else settings.on - alert))
                    if (wantsOn && !isAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(alert.title), Modifier.weight(1f))
            Switch(isOn, onCheckedChange = null)
        }
        if (alert == Alert.GOAL_MET && isOn) {
            Text(stringResource(R.string.step_goal), style = MaterialTheme.typography.labelLarge)
            Choice(STEP_GOALS.map { it to STEP_GOAL_NAMES.getValue(it) }, settings.stepGoal) { onChange(settings.copy(stepGoal = it)) }
        }
    }
}

private val STEP_GOAL_NAMES =
    mapOf(
        5_000 to R.string.goal_5000,
        8_000 to R.string.goal_8000,
        10_000 to R.string.goal_10000,
        12_000 to R.string.goal_12000,
    )
