package io.github.seanlmccullough.localwearable.ui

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.seanlmccullough.localwearable.R
import kotlinx.coroutines.launch

/** Pairing and log sharing, offered both before a ring is paired and in settings. */
@Composable
fun RingActions(
    viewModel: TodayViewModel,
    pairLabel: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }
    val pair = rememberPairing(onPaired = viewModel::pair, onProblem = { problem = it })
    OutlinedButton(
        onClick = {
            problem = null
            pair()
        },
    ) { Text(stringResource(pairLabel)) }
    problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    TextButton(onClick = { scope.launch { context.startActivity(viewModel.shareLogIntent()) } }) {
        Text(stringResource(R.string.share_log))
    }
}
