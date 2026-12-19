package io.github.seanlmccullough.localwearable.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.overview.Topic

/**
 * Current values side by side. Tapping one opens [panel] under its row, so the tiles never move around.
 */
@Composable
internal fun TodayTiles(
    today: Today,
    onAddProfile: () -> Unit,
    open: Detail?,
    onToggle: (Detail) -> Unit,
    panel: @Composable (Detail) -> Unit,
) {
    fun look(
        detail: Detail,
        modifier: Modifier,
    ) = Look(modifier, detail == open) { onToggle(detail) }
    val tiles =
        listOf<Pair<Detail, @Composable (Modifier) -> Unit>>(
            Detail.HEART_RATE to { HeartRateTile(today, look(Detail.HEART_RATE, it)) },
            Detail.STEPS to { StepsTile(today, look(Detail.STEPS, it)) },
            Detail.ENERGY to { EnergyTile(today.energy, onAddProfile, look(Detail.ENERGY, it)) },
            Detail.BLOOD_OXYGEN to { OxygenTile(today, look(Detail.BLOOD_OXYGEN, it)) },
        )
    // Large text needs the whole width.
    val isLargeText = LocalDensity.current.fontScale > 1.3f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns =
            when {
                isLargeText -> 1
                maxWidth >= 600.dp -> 4
                else -> 2
            }
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (row in tiles.chunked(columns)) {
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((_, tile) in row) tile(Modifier.weight(1f).fillMaxHeight())
                }
                row.find { it.first == open }?.let { panel(it.first) }
            }
        }
    }
}

/** How a tile is placed, whether its panel is open, and what tapping it does. */
private class Look(
    val modifier: Modifier,
    val isOpen: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun Tile(
    label: Int,
    value: String?,
    look: Look,
    details: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val state = stringResource(if (look.isOpen) R.string.shown else R.string.hidden)
    Card(
        look.modifier,
        colors =
            if (look.isOpen) {
                CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
            } else {
                CardDefaults.cardColors()
            },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clickable(role = Role.Button, onClick = look.onClick)
                .semantics { stateDescription = state }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            Text(value ?: stringResource(R.string.no_data), style = MaterialTheme.typography.headlineSmall)
            details()
        }
    }
}

@Composable
private fun Line(text: String) = Text(text, style = MaterialTheme.typography.bodySmall)

@Composable
private fun HeartRateTile(
    today: Today,
    look: Look,
) = Tile(R.string.heart_rate, today.heartRate?.let { stringResource(R.string.bpm, it.value) }, look) {
    today.heartRate?.let { Line(formatTime(it.at)) }
    today.heartRateRange?.let { Line(stringResource(R.string.range_today, it.min, it.max)) }
}

@Composable
private fun StepsTile(
    today: Today,
    look: Look,
) = Tile(R.string.steps, today.steps?.let { "%,d".format(it) }, look) {
    val usual = today.overview.find { it.topic == Topic.STEPS }?.usual
    when {
        today.steps == null -> {
            Line(stringResource(R.string.not_worn_today))
        }

        usual != null -> {
            // To the nearest hundred, because it is only a middle value of some days.
            Line(stringResource(R.string.usual, (usual + 50) / 100 * 100))
            Line(stringResource(R.string.by_this_time))
        }

        else -> {
            Line(stringResource(R.string.so_far_today))
        }
    }
}

@Composable
private fun EnergyTile(
    energy: EnergyToday?,
    onAddProfile: () -> Unit,
    look: Look,
) {
    if (energy == null) {
        Tile(
            R.string.energy,
            null,
            Look(look.modifier, isOpen = false, onAddProfile),
        ) { Line(stringResource(R.string.energy_needs_profile)) }
        return
    }
    Tile(R.string.energy, energyText(energy.unit, energy.resting + (energy.active ?: 0)), look) {
        energy.active?.let { Line(stringResource(R.string.energy_active, energyText(energy.unit, it))) }
        Line(stringResource(R.string.energy_estimate))
    }
}

/** Measured from its panel, so that every tile looks and works the same. */
@Composable
private fun OxygenTile(
    today: Today,
    look: Look,
) = Tile(R.string.blood_oxygen, today.recentOxygen.firstOrNull()?.let { stringResource(R.string.percent, it.value) }, look) {
    today.recentOxygen.firstOrNull()?.let { Line(formatTime(it.at)) }
    val hint =
        when {
            today.measure.running -> R.string.measuring
            today.isRecording -> R.string.measure_after_recording
            else -> R.string.tap_to_measure
        }
    Line(stringResource(hint))
}
