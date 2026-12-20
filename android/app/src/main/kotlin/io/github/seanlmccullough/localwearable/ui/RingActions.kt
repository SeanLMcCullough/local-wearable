package io.github.seanlmccullough.localwearable.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.ui.history.BatteryChart
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
import io.github.seanlmccullough.localwearable.ui.ring.RingIllustration
import io.github.seanlmccullough.localwearable.ui.ring.RingPose
import io.github.seanlmccullough.localwearable.ui.ring.RingSize
import io.github.seanlmccullough.localwearable.ui.ring.SpinnableRing
import io.github.seanlmccullough.localwearable.ui.ring.shownFinish
import io.github.seanlmccullough.localwearable.ui.ring.size
import io.github.seanlmccullough.localwearable.ui.settings.Choice
import kotlinx.coroutines.launch

/** Pairing, offered both before a ring is paired and in settings. */
@Composable
fun RingActions(
    viewModel: TodayViewModel,
    pairLabel: Int,
    canRemove: Boolean = false,
) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    if (canRemove) {
        today?.ring?.let {
            RingColour(it, viewModel::choose)
            HeartRateSetting(it.heartRateEvery, it.heartRateSetTo, viewModel::setHeartRateEvery)
        }
        val battery by viewModel.battery.collectAsStateWithLifecycle()
        BatteryChart(battery)
        val pausedSince = today?.pausedSince
        if (pausedSince == null) PauseRing(viewModel::pauseRing) else PausedCard(pausedSince, viewModel::resumeRing)
    }
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    val pair =
        rememberPairing(R.string.pick_title, exclude = today?.ring?.address, onPaired = viewModel::pair, onProblem = { problem = it })
    OutlinedButton(
        onClick = {
            problem = null
            pair()
        },
    ) { Text(stringResource(pairLabel)) }
    problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    if (canRemove) RemoveRing(viewModel::removeRing)
}

@Composable
fun ShareLogButton(viewModel: TodayViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    TextButton(onClick = { scope.launch { context.startActivity(viewModel.shareLogIntent()) } }) {
        Text(stringResource(R.string.share_log))
    }
}

/** Shows the ring in the colour its name suggests, until the person chooses another. */
@Composable
private fun RingColour(
    ring: Ring,
    onChoose: (RingFinish) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        val finish = ring.shownFinish
        SpinnableRing(finish, ring.size, 120.dp)
        RingIllustration(finish, ring.size, RingPose.LYING, 120.dp)
    }
    Text(stringResource(R.string.ring_colour), style = MaterialTheme.typography.labelLarge)
    Choice(
        listOf(
            RingFinish.SILVER to R.string.silver,
            RingFinish.BLACK to R.string.black,
            RingFinish.ROSE_GOLD to if (ring.size == RingSize.SMALL) R.string.rose_gold else R.string.gold,
        ),
        ring.shownFinish,
        onChoose,
    )
}

@Composable
private fun RemoveRing(onRemove: () -> Unit) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    TextButton({ isAsking = true }) {
        Text(stringResource(R.string.remove_ring), color = MaterialTheme.colorScheme.error)
    }
    if (!isAsking) return
    AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.remove_ring_title)) },
        text = { Text(stringResource(R.string.remove_ring_help)) },
        confirmButton = {
            TextButton({
                isAsking = false
                onRemove()
            }) { Text(stringResource(R.string.remove), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
