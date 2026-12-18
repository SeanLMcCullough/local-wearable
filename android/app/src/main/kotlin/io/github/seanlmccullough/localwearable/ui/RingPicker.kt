package io.github.seanlmccullough.localwearable.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.ble.Closeness
import io.github.seanlmccullough.localwearable.ble.NearbyRing
import io.github.seanlmccullough.localwearable.ble.nearbyRings
import kotlinx.coroutines.flow.catch

/** Lists rings in range, so people can tell apart ones that share a name. */
@Composable
internal fun RingPicker(
    onPick: (NearbyRing) -> Unit,
    onCancel: () -> Unit,
    onFailed: () -> Unit,
) {
    val context = LocalContext.current
    val rings by produceState(emptyList<NearbyRing>()) {
        nearbyRings(context).catch { onFailed() }.collect { value = it }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.pick_help))
                if (rings.isEmpty()) Text(stringResource(R.string.pick_searching))
                rings.forEach { ring ->
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(ring) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(ring.name, style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.pick_address, ring.address.takeLast(5)))
                        }
                        Text(
                            stringResource(
                                when (ring.closeness) {
                                    Closeness.TOUCHING -> R.string.very_close
                                    Closeness.NEAR -> R.string.nearby
                                    Closeness.FAR -> R.string.further_away
                                },
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
