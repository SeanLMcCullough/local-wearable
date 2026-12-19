package io.github.seanlmccullough.localwearable.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.overview.Comparison
import io.github.seanlmccullough.localwearable.overview.Insight
import io.github.seanlmccullough.localwearable.overview.Topic

/** Plain sentences about how today compares. Tapping one opens its chart. */
@Composable
internal fun OverviewCard(
    insights: List<Insight>,
    onOpen: (Topic) -> Unit,
) {
    if (insights.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.overview),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        insights.forEachIndexed { i, insight ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(insight.topic) }.padding(16.dp, 12.dp)) {
                Text(fact(insight), style = MaterialTheme.typography.bodyLarge)
                comparison(insight)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        if (insights.all { it.usual == null }) {
            Text(
                stringResource(R.string.overview_learning),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun fact(insight: Insight): String =
    when (insight.topic) {
        Topic.SLEEP -> stringResource(R.string.overview_sleep, durationText(insight.value))
        Topic.NIGHT_HEART_RATE -> stringResource(R.string.overview_heart_rate, insight.value)
        Topic.STEPS -> stringResource(R.string.overview_steps, insight.value)
    }

@Composable
private fun comparison(insight: Insight): String? {
    val usual = insight.usual ?: return null
    val words =
        when (insight.comparison) {
            Comparison.MORE -> {
                when (insight.topic) {
                    Topic.SLEEP -> R.string.compare_more
                    Topic.NIGHT_HEART_RATE -> R.string.compare_higher
                    Topic.STEPS -> R.string.compare_more_by_now
                }
            }

            Comparison.LESS -> {
                when (insight.topic) {
                    Topic.SLEEP -> R.string.compare_less
                    Topic.NIGHT_HEART_RATE -> R.string.compare_lower
                    Topic.STEPS -> R.string.compare_fewer_by_now
                }
            }

            else -> {
                return stringResource(R.string.compare_same)
            }
        }
    return stringResource(words, if (insight.topic == Topic.SLEEP) durationText(usual) else "%,d".format(usual))
}

@Composable
internal fun durationText(minutes: Int): String =
    if (minutes < 60) stringResource(R.string.minutes, minutes) else stringResource(R.string.hours_minutes, minutes / 60, minutes % 60)
