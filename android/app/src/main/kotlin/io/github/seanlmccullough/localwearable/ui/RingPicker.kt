package io.github.seanlmccullough.localwearable.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.ble.Closeness
import io.github.seanlmccullough.localwearable.ble.NearbyRing
import io.github.seanlmccullough.localwearable.nearbyRings
import kotlinx.coroutines.flow.catch

/** How long after the list moved a tap may still be meant for what was there before. */
private const val SETTLE_MILLIS = 700L

/**
 * Lists rings in range, so people can tell apart ones that share a name.
 *
 * @param exclude the address of a ring that is already in use
 */
@Composable
internal fun RingPicker(
    title: Int,
    exclude: String?,
    onPick: (NearbyRing) -> Unit,
    onCancel: () -> Unit,
    onFailed: () -> Unit,
) {
    val context = LocalContext.current
    var showsOthers by rememberSaveable { mutableStateOf(false) }
    val devices by produceState(emptyList<NearbyRing>()) {
        nearbyRings(context).catch { onFailed() }.collect { value = it }
    }
    val (rings, others) = devices.filter { it.address != exclude }.partition { it.isRing }
    // Other devices are only ever added at the end, but a new ring pushes them down.
    val movedAt = remember(rings.size) { SystemClock.elapsedRealtime() }
    val pick = { ring: NearbyRing -> if (SystemClock.elapsedRealtime() - movedAt > SETTLE_MILLIS) onPick(ring) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.pick_help))
                if (rings.isEmpty()) Text(stringResource(R.string.pick_searching))
                rings.forEach { key(it.address) { Device(it, pick) } }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().toggleable(showsOthers, role = Role.Switch) { showsOthers = it },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.pick_any_name), Modifier.weight(1f))
                    Switch(checked = showsOthers, onCheckedChange = null)
                }
                if (showsOthers) {
                    Text(stringResource(R.string.pick_any_name_help), style = MaterialTheme.typography.bodySmall)
                    others.forEach { key(it.address) { Device(it, pick) } }
                }
            }
        },
        confirmButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Device(
    device: NearbyRing,
    onPick: (NearbyRing) -> Unit,
) {
    val isTouching = device.closeness == Closeness.TOUCHING
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = { onPick(device) },
        modifier = Modifier.fillMaxWidth(),
        enabled = device.closeness != Closeness.GONE,
        colors =
            CardDefaults.cardColors(
                containerColor = if (isTouching) colors.primaryContainer else colors.surfaceContainerHighest,
                contentColor = if (isTouching) colors.onPrimaryContainer else colors.onSurface,
            ),
    ) {
        Row(Modifier.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.pick_address, device.address.takeLast(5)), style = MaterialTheme.typography.bodySmall)
            }
            Text(
                stringResource(
                    when (device.closeness) {
                        Closeness.TOUCHING -> R.string.very_close
                        Closeness.NEAR -> R.string.nearby
                        Closeness.FAR -> R.string.not_close
                        Closeness.GONE -> R.string.gone_quiet
                    },
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
