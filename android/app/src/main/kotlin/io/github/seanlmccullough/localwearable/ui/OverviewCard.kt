package io.github.seanlmccullough.localwearable.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.overview.Comparison
import io.github.seanlmccullough.localwearable.overview.Insight
import io.github.seanlmccullough.localwearable.overview.Topic

/** Plain sentences about how today compares. Tapping one opens [panel] under it. */
@Composable
internal fun OverviewCard(
    insights: List<Insight>,
    open: Detail?,
    onToggle: (Detail) -> Unit,
    panel: @Composable (Detail) -> Unit,
) {
    if (insights.isEmpty()) return
    Card(Modifier.fillMaxWidth().animateContentSize()) {
        Text(
            stringResource(R.string.overview),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        insights.forEachIndexed { i, insight ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            val detail =
                when (insight.topic) {
                    Topic.SLEEP -> Detail.SLEEP
                    Topic.NIGHT_HEART_RATE -> Detail.NIGHT_HEART_RATE
                    Topic.STEPS -> Detail.STEPS
                }
            val state = stringResource(if (detail == open) R.string.shown else R.string.hidden)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onToggle(detail) }
                    .semantics { stateDescription = state }
                    .padding(16.dp, 8.dp),
            ) {
                Text(fact(insight), style = MaterialTheme.typography.bodyLarge)
                comparison(insight)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            if (detail == open) panel(detail)
        }
        if (insights.all { it.usual == null }) {
            Text(
                stringResource(R.string.overview_learning),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        if (insights.count { it.isUnusual } > 1) {
            Text(
                stringResource(R.string.overview_unusual),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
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
    val text = stringResource(words, if (insight.topic == Topic.SLEEP) durationText(usual) else "%,d".format(usual))
    return if (insight.isUnusual) stringResource(R.string.compare_unusual, text) else text
}

@Composable
internal fun durationText(minutes: Int): String =
    when {
        minutes < 60 -> stringResource(R.string.minutes, minutes)
        minutes % 60 == 0 -> stringResource(R.string.hours, minutes / 60)
        else -> stringResource(R.string.hours_minutes, minutes / 60, minutes % 60)
    }
