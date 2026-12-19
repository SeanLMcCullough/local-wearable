package io.github.seanlmccullough.localwearable.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.sync.HEART_RATE_CHOICES
import io.github.seanlmccullough.localwearable.sync.RECOMMENDED_HEART_RATE
import io.github.seanlmccullough.localwearable.sync.heartRateEnds
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

private val RED = Color(0xFFC62828)
private val AMBER = Color(0xFFF9A825)

/**
 * How often the ring reads heart rate, with what each choice costs.
 *
 * @param saved what the person last chose
 * @param inUse what the ring last accepted
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HeartRateSetting(
    saved: Int,
    inUse: Int?,
    onSave: (Int) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.heart_rate_reading),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            // Starts again from what was saved, for example after a backup is restored.
            key(saved) {
                val choices = HEART_RATE_CHOICES
                val slider =
                    rememberSliderState(
                        value = saved.toFloat(),
                        steps = choices.last - choices.first - 1,
                        trackRange = choices.first.toFloat()..choices.last.toFloat(),
                    )
                val chosen = slider.value.roundToInt()
                val chosenText = pluralStringResource(R.plurals.every_minutes, chosen, chosen)
                Text(chosenText, style = MaterialTheme.typography.headlineSmall)
                Slider(
                    slider,
                    onValueChange = { slider.value = it },
                    modifier = Modifier.keepsSwipes().semantics { contentDescription = chosenText },
                    track = { PaceTrack() },
                )
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    EndLabel(R.string.more_detail, R.string.more_battery, Alignment.Start)
                    EndLabel(R.string.less_detail, R.string.less_battery, Alignment.End)
                }
                val ends = heartRateEnds(chosen)
                Text(
                    stringResource(
                        when {
                            ends != null -> R.string.pace_fast
                            chosen == RECOMMENDED_HEART_RATE -> R.string.pace_recommended
                            else -> R.string.pace_slow
                        },
                    ),
                )
                ends?.let { PaceWarning(it) }
                if (chosen == saved) {
                    Text(
                        stringResource(if (inUse == saved) R.string.pace_active else R.string.pace_waiting),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Button({ onSave(chosen) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.use_this_setting)) }
                }
            }
        }
    }
}

/** Dragging from either end would otherwise mean going back. The handle can be touched a little past the ends. */
@Composable
private fun Modifier.keepsSwipes(): Modifier {
    val beyond = with(LocalDensity.current) { 24.dp.toPx() }
    return systemGestureExclusion { Rect(-beyond, 0f, it.size.width + beyond, it.size.height.toFloat()) }
}

/** Red and yellow where the ring can't keep up, and a dot for each choice. */
@Composable
private fun PaceTrack() {
    val fine = MaterialTheme.colorScheme.primary
    val dot = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val steps = HEART_RATE_CHOICES.last - HEART_RATE_CHOICES.first

        fun x(choice: Float) = size.width * (choice - HEART_RATE_CHOICES.first) / steps
        // Halfway between the last risky choice and the first safe one.
        val safeFrom = x(RECOMMENDED_HEART_RATE - 0.5f)
        val corner = CornerRadius(size.height / 2)
        drawRoundRect(fine, Offset.Zero, size, corner)
        drawRoundRect(Brush.horizontalGradient(listOf(RED, AMBER), endX = safeFrom), Offset.Zero, Size(safeFrom, size.height), corner)
        // Square where the two meet.
        drawRect(AMBER, Offset(safeFrom - size.height / 2, 0f), Size(size.height / 2, size.height))
        drawRect(fine, Offset(safeFrom, 0f), Size(size.height / 2, size.height))
        for (choice in HEART_RATE_CHOICES) {
            val centre = x(choice.toFloat()).coerceIn(size.height / 2, size.width - size.height / 2)
            drawCircle(dot, 2.dp.toPx(), Offset(centre, size.height / 2))
        }
    }
}

@Composable
private fun EndLabel(
    first: Int,
    second: Int,
    side: Alignment.Horizontal,
) {
    val align = if (side == Alignment.Start) TextAlign.Start else TextAlign.End
    Column(horizontalAlignment = side) {
        Text(stringResource(first), style = MaterialTheme.typography.labelLarge, textAlign = align)
        Text(stringResource(second), style = MaterialTheme.typography.bodySmall, textAlign = align)
    }
}

@Composable
private fun PaceWarning(ends: LocalTime) {
    val isDark = isSystemInDarkTheme()
    // Before noon, most of the day is lost.
    val isSevere = ends.hour < 12
    val colors = MaterialTheme.colorScheme
    val background = if (isSevere) colors.errorContainer else Color(if (isDark) 0xFF4A3A00 else 0xFFFFECB3)
    val text = if (isSevere) colors.onErrorContainer else Color(if (isDark) 0xFFFFE08A else 0xFF3E2F00)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(ends)
    Card(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.cardColors(containerColor = background, contentColor = text),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.pace_warning_title, time), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.pace_warning, time), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
