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
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.health.HealthConnect
import io.github.seanlmccullough.localwearable.health.HealthKind

data class HealthState(
    val availability: HealthConnect.Availability,
    val shared: Set<HealthKind>,
    val waiting: Int,
)

/** @param onChanged called after the person answers Android's permission screen */
@Composable
internal fun HealthSection(
    state: HealthState?,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val request =
        rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { onChanged() }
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
            val ask = { request.launch(HealthKind.entries.map { it.permission }.toSet()) }
            if (state.shared.isEmpty()) {
                Button(ask) { Text(stringResource(R.string.connect)) }
            } else {
                val names = state.shared.sorted().map { stringResource(it.label) }
                Text(stringResource(R.string.health_sharing, names.joinToString()))
                if (state.waiting > 0) Text(pluralStringResource(R.plurals.waiting_to_share, state.waiting, state.waiting))
                if (state.shared.size < HealthKind.entries.size) {
                    OutlinedButton(ask) { Text(stringResource(R.string.health_share_more)) }
                }
            }
            TextButton({ context.startActivity(HealthConnectClient.getHealthConnectManageDataIntent(context)) }) {
                Text(stringResource(R.string.health_manage))
            }
        }
    }
}

private val HealthKind.label: Int
    get() =
        when (this) {
            HealthKind.HEART_RATE -> R.string.heart_rate
            HealthKind.STEPS -> R.string.steps
            HealthKind.BLOOD_OXYGEN -> R.string.blood_oxygen
            HealthKind.SLEEP -> R.string.sleep
            HealthKind.EXERCISE -> R.string.exercise
        }

private const val PLAY_STORE = "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"
