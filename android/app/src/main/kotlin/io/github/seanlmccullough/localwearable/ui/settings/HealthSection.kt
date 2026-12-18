package io.github.seanlmccullough.localwearable.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.health.HealthConnect

data class HealthState(
    val availability: HealthConnect.Availability,
    val shared: Set<Metric>,
    val waiting: Int,
)

/** @param onChanged called whenever the permissions might have changed, including outside the app */
@Composable
internal fun HealthSection(
    state: HealthState?,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val request =
        rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { onChanged() }
    LifecycleResumeEffect(Unit) {
        onChanged()
        onPauseOrDispose {}
    }
    Text(stringResource(R.string.health_help))
    if (state == null) return
    when (state.availability) {
        HealthConnect.Availability.UNAVAILABLE -> {
            Text(stringResource(R.string.health_unavailable))
        }

        HealthConnect.Availability.NEEDS_UPDATE -> {
            Text(stringResource(R.string.health_needs_update))
            OutlinedButton({
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, PLAY_STORE.toUri()))
                } catch (_: ActivityNotFoundException) {
                    // There is no Play Store to open, and the text already says what to install.
                }
            }) { Text(stringResource(R.string.open_play_store)) }
        }

        HealthConnect.Availability.READY -> {
            val ask = { request.launch(HealthConnect.PERMISSIONS.values.toSet()) }
            if (state.shared.isEmpty()) {
                Button(ask) { Text(stringResource(R.string.connect)) }
            } else {
                val names =
                    HealthConnect.PERMISSIONS.keys
                        .filter { it in state.shared }
                        .map { stringResource(it.label) }
                Text(stringResource(R.string.health_sharing, names.joinToString()))
                if (state.waiting > 0) Text(pluralStringResource(R.plurals.waiting_to_share, state.waiting, state.waiting))
                if (state.shared != HealthConnect.PERMISSIONS.keys) {
                    OutlinedButton(ask) { Text(stringResource(R.string.health_share_more)) }
                }
            }
            TextButton({ context.startActivity(HealthConnectClient.getHealthConnectManageDataIntent(context)) }) {
                Text(stringResource(R.string.health_manage))
            }
        }
    }
}

private val Metric.label: Int
    get() =
        when (this) {
            Metric.HEART_RATE -> R.string.heart_rate
            Metric.STEPS -> R.string.steps
            Metric.BLOOD_OXYGEN -> R.string.blood_oxygen
            Metric.SLEEP_STAGE -> R.string.sleep
        }

private const val PLAY_STORE = "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"
