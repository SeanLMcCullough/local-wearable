package io.github.seanlmccullough.localwearable.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One numbered instruction, with anything needed to carry it out below it. */
@Composable
fun Step(
    number: Int,
    text: Int,
    content: @Composable () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("$number.", style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
        }
        content()
    }
}
