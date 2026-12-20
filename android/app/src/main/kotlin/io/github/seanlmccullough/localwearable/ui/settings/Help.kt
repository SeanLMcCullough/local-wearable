package io.github.seanlmccullough.localwearable.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R

private enum class Topic(
    val title: Int,
    val body: Int,
) {
    SYNC(R.string.help_sync_title, R.string.help_sync_body),
    CONNECT(R.string.help_connect_title, R.string.help_connect_body),
    WRONG_RING(R.string.help_wrong_title, R.string.help_wrong_body),
    READINGS(R.string.help_readings_title, R.string.help_readings_body),
    RECORDINGS(R.string.help_recordings_title, R.string.help_recordings_body),
    EXERCISE(R.string.help_exercise_title, R.string.help_exercise_body),
    ENERGY(R.string.help_energy_title, R.string.help_energy_body),
    HEALTH(R.string.help_health_title, R.string.help_health_body),
    HOME_ASSISTANT(R.string.help_ha_title, R.string.help_ha_body),
    EXPORT(R.string.help_export_title, R.string.help_export_body),
    DATA(R.string.help_data_title, R.string.help_data_body),
    SUPPORT(R.string.help_support_title, R.string.help_support_body),
    PROBLEM(R.string.help_problem_title, R.string.help_problem_body),
}

/** Tapping a title shows or hides its text. One is open at a time, to keep the page short. */
@Composable
internal fun HelpTopics() {
    var open by rememberSaveable { mutableStateOf<Topic?>(null) }
    Column {
        Topic.entries.forEach { topic ->
            val isOpen = topic == open
            val state = stringResource(if (isOpen) R.string.shown else R.string.hidden)
            HorizontalDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { open = if (isOpen) null else topic }
                    .semantics { stateDescription = state }
                    .padding(vertical = 14.dp),
            ) {
                Text(stringResource(topic.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(if (isOpen) "\u2212" else "+", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyLarge)
            }
            if (isOpen) Text(stringResource(topic.body), Modifier.padding(bottom = 16.dp))
        }
    }
}
