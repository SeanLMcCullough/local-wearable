package io.github.seanlmccullough.localwearable.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.insights.Contributor
import io.github.seanlmccullough.localwearable.insights.DayInsights
import io.github.seanlmccullough.localwearable.insights.Part
import io.github.seanlmccullough.localwearable.insights.Usual
import io.github.seanlmccullough.localwearable.ui.durationText
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** One score in full: the dial, then each input against the wearer's usual range. */
@Composable
fun InsightDetail(
    kind: ScoreKind,
    insights: DayInsights,
    onBack: () -> Unit,
    onAddProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isExplaining by rememberSaveable { mutableStateOf(false) }
    val score = insights.score(kind)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextButton(onBack) { Text(stringResource(R.string.back_to_today)) }
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(kind.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                if (insights.isLearning) LearningButton { isExplaining = true }
            }
            Dial(
                score?.value,
                DETAIL_DIAL,
                16.dp,
                MaterialTheme.colorScheme.surface,
                MaterialTheme.typography.displayMedium,
                scoreDescription(kind, score),
            )
            Text(
                score?.band?.let { stringResource(it.title) } ?: stringResource(R.string.no_data),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (kind == ScoreKind.READINESS) {
                readinessWhy(insights)?.let { Text(it, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        score?.adjustment?.takeIf { it != 0 }?.let {
            Text(
                stringResource(if (it > 0) R.string.adjusted_up else R.string.adjusted_down, kotlin.math.abs(it), insights.checkIns),
                Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (score != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(stringResource(R.string.what_went_in), style = MaterialTheme.typography.titleMedium)
                    for (c in score.contributors) ContributorRow(c)
                }
            }
        }
    }
    if (isExplaining) LearningDialog(insights, onAddProfile) { isExplaining = false }
}

@Composable
private fun ContributorRow(c: Contributor) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(c.part.title), Modifier.weight(1f))
            c.value?.let { Text(valueText(c.part, it)) }
        }
        val usual = c.usual
        if (usual != null && c.value != null) {
            RangeBar(c.value, usual)
            Text(
                stringResource(
                    R.string.usual_for_you,
                    valueText(c.part, usual.value - usual.spread),
                    valueText(
                        c.part,
                        usual.value + usual.spread,
                    ),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                stringResource(c.part.explanation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The usual range shaded, with a dot for this day, over three spreads either side. */
@Composable
private fun RangeBar(
    value: Double,
    usual: Usual,
) {
    val colors = MaterialTheme.colorScheme
    val surface = colors.surfaceContainerHighest
    // The usual range in the dial's colour, the rest as its track, and this day as a dot ringed in the card colour.
    val range = fillFor(colors.primary, colors.onSurface, surface)
    val track = trackFor(range, surface)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val low = usual.value - 3 * usual.spread
        val span = 6 * usual.spread

        fun x(v: Double) = (((v - low) / span).coerceIn(0.0, 1.0) * size.width).toFloat()
        val bar = 6.dp.toPx()
        val top = (size.height - bar) / 2
        drawRoundRect(track, Offset(0f, top), Size(size.width, bar), CornerRadius(bar / 2))
        drawRect(
            range,
            Offset(x(usual.value - usual.spread), top),
            Size(x(usual.value + usual.spread) - x(usual.value - usual.spread), bar),
        )
        val dot = Offset(x(value), size.height / 2)
        drawCircle(surface, size.height / 2 + 2.dp.toPx(), dot)
        drawCircle(colors.onSurface, size.height / 2, dot)
    }
}

private val Part.title: Int
    get() =
        when (this) {
            Part.OVERNIGHT_HEART_RATE -> R.string.part_overnight_heart_rate
            Part.SLEEP -> R.string.part_sleep
            Part.ACTIVITY_BALANCE -> R.string.part_activity_balance
            Part.REGULARITY -> R.string.part_regularity
            Part.TIME_ASLEEP -> R.string.part_time_asleep
            Part.TIMING -> R.string.part_timing
            Part.UNBROKEN -> R.string.part_unbroken
            Part.DEEP -> R.string.part_deep
            Part.STEPS -> R.string.part_steps
            Part.ACTIVE_MINUTES -> R.string.part_active_minutes
            Part.STILL_HOURS -> R.string.part_still_hours
        }

/** For inputs measured against a fixed scale rather than the wearer's usual range. */
private val Part.explanation: Int
    get() =
        when (this) {
            Part.SLEEP -> R.string.explain_sleep
            Part.REGULARITY -> R.string.explain_regularity
            Part.UNBROKEN -> R.string.explain_unbroken
            else -> R.string.explain_learning
        }

@Composable
private fun valueText(
    part: Part,
    value: Double,
): String =
    when (part) {
        Part.OVERNIGHT_HEART_RATE -> {
            stringResource(R.string.bpm, value.roundToInt())
        }

        Part.SLEEP, Part.REGULARITY -> {
            stringResource(R.string.out_of_100, value.roundToInt())
        }

        Part.TIME_ASLEEP -> {
            durationText(value.roundToInt().coerceAtLeast(0))
        }

        Part.TIMING -> {
            LocalTime.MIDNIGHT
                .plusMinutes(
                    Math.floorMod(value.roundToInt(), 24 * 60).toLong(),
                ).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        }

        Part.UNBROKEN -> {
            stringResource(R.string.awake_for, durationText(value.roundToInt().coerceAtLeast(0)))
        }

        Part.DEEP -> {
            stringResource(R.string.percent, (value * 100).roundToInt().coerceAtLeast(0))
        }

        Part.STEPS, Part.ACTIVITY_BALANCE -> {
            stringResource(R.string.steps_count, value.roundToInt().coerceAtLeast(0))
        }

        Part.ACTIVE_MINUTES -> {
            stringResource(R.string.minutes_count, value.roundToInt().coerceAtLeast(0))
        }

        Part.STILL_HOURS -> {
            stringResource(R.string.hours_count, value.roundToInt().coerceAtLeast(0))
        }
    }
