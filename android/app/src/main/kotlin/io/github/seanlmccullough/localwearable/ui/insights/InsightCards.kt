package io.github.seanlmccullough.localwearable.ui.insights

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.insights.Band
import io.github.seanlmccullough.localwearable.insights.DayInsights
import io.github.seanlmccullough.localwearable.insights.Note
import io.github.seanlmccullough.localwearable.insights.NoteKind
import io.github.seanlmccullough.localwearable.insights.Part
import io.github.seanlmccullough.localwearable.insights.ResilienceLevel
import io.github.seanlmccullough.localwearable.insights.Score
import io.github.seanlmccullough.localwearable.insights.Tuning
import io.github.seanlmccullough.localwearable.ui.durationText
import kotlin.math.roundToInt

enum class ScoreKind(
    val title: Int,
) {
    READINESS(R.string.readiness),
    SLEEP(R.string.sleep),
    ACTIVITY(R.string.activity),
}

internal fun DayInsights.score(kind: ScoreKind): Score? =
    when (kind) {
        ScoreKind.READINESS -> readiness
        ScoreKind.SLEEP -> sleep
        ScoreKind.ACTIVITY -> activity
    }

internal val Band.title: Int
    get() =
        when (this) {
            Band.PAY_ATTENTION -> R.string.band_pay_attention
            Band.FAIR -> R.string.band_fair
            Band.GOOD -> R.string.band_good
            Band.OPTIMAL -> R.string.band_optimal
        }

internal val ResilienceLevel.title: Int
    get() =
        when (this) {
            ResilienceLevel.LIMITED -> R.string.resilience_limited
            ResilienceLevel.ADEQUATE -> R.string.resilience_adequate
            ResilienceLevel.SOLID -> R.string.resilience_solid
            ResilienceLevel.STRONG -> R.string.resilience_strong
            ResilienceLevel.EXCEPTIONAL -> R.string.resilience_exceptional
        }

/** The top of Today: readiness large, sleep and activity beside each other, then anything unusual. */
@Composable
fun TodayInsights(
    /** Null while loading, which keeps the cards in place instead of pushing the page down later. */
    insights: DayInsights?,
    onOpen: (ScoreKind) -> Unit,
    onAddProfile: () -> Unit,
    onOpenNight: () -> Unit,
    onCheckIn: () -> Unit = {},
) {
    var isExplaining by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val readiness = insights?.readiness
    val isLoading = insights == null
    Card(
        onClick = { onOpen(ScoreKind.READINESS) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Dial(
                readiness?.value,
                LARGE_DIAL,
                12.dp,
                colors.primaryContainer,
                MaterialTheme.typography.displaySmall,
                scoreDescription(ScoreKind.READINESS, readiness),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.readiness), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    CheckInButton(onCheckIn)
                    if (insights?.isLearning == true) LearningButton { isExplaining = true }
                }
                Text(
                    readiness?.band?.let { stringResource(it.title) } ?: if (isLoading) "" else stringResource(R.string.no_data),
                    style = MaterialTheme.typography.headlineSmall,
                )
                insights?.let { readinessWhy(it) }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallScore(ScoreKind.SLEEP, insights?.sleep, insights?.let { sleepCaption(it) }, isLoading, Modifier.weight(1f), onCheckIn) {
            onOpen(ScoreKind.SLEEP)
        }
        SmallScore(
            ScoreKind.ACTIVITY,
            insights?.activity,
            insights?.let { activityCaption(it) },
            isLoading,
            Modifier.weight(1f),
            onCheckIn,
        ) {
            onOpen(ScoreKind.ACTIVITY)
        }
    }
    if (insights == null) return
    if (insights.seemsOff && !insights.hasCheckedIn) CheckInPrompt(insights, onCheckIn)
    if (insights.notes.isNotEmpty()) UnusualCard(insights.notes, onOpenNight)
    if (isExplaining) LearningDialog(insights, onAddProfile) { isExplaining = false }
}

@Composable
private fun SmallScore(
    kind: ScoreKind,
    score: Score?,
    caption: String?,
    isLoading: Boolean,
    modifier: Modifier,
    onCheckIn: () -> Unit,
    onClick: () -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest
    Card(onClick = onClick, modifier = modifier) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(kind.title), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                CheckInButton(onCheckIn)
            }
            Dial(score?.value, SMALL_DIAL, 9.dp, surface, MaterialTheme.typography.titleLarge, scoreDescription(kind, score))
            Text(
                score?.band?.let { stringResource(it.title) } ?: if (isLoading) "" else stringResource(R.string.no_data),
                style = MaterialTheme.typography.titleMedium,
            )
            caption?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun CheckInButton(onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(32.dp)) {
        Icon(painterResource(R.drawable.ic_pencil), stringResource(R.string.check_in_action), Modifier.size(18.dp))
    }
}

/** Shown only when recent check-ins and Readiness disagreed, and not yet answered today. */
@Composable
private fun CheckInPrompt(
    insights: DayInsights,
    onCheckIn: () -> Unit,
) {
    Card(onClick = onCheckIn, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp, 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_pencil), null, Modifier.size(20.dp))
            Text(
                stringResource(R.string.check_in_prompt, insights.readiness?.band?.let { stringResource(it.title) } ?: ""),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.check_in_action_short),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun LearningButton(onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(32.dp)) {
        Icon(painterResource(R.drawable.ic_info), stringResource(R.string.learning_title), Modifier.size(20.dp))
    }
}

@Composable
internal fun LearningDialog(
    insights: DayInsights,
    onAddProfile: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.learning_title)) },
        text = {
            Text(
                if (insights.hasProfile) {
                    stringResource(R.string.learning_body, insights.ownNights, Tuning.LEARNING_LEAST, Tuning.LEARNING_MOST)
                } else {
                    stringResource(R.string.learning_body_no_profile, insights.ownNights, Tuning.LEARNING_LEAST, Tuning.LEARNING_MOST)
                },
            )
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ok)) } },
        dismissButton =
            if (insights.hasProfile) {
                null
            } else {
                {
                    TextButton({
                        onDismiss()
                        onAddProfile()
                    }) { Text(stringResource(R.string.add_profile)) }
                }
            },
    )
}

/** Amber that reads on the app's neutral cards in both modes, checked at 5.6 and 7.8 to 1. */
@Composable
private fun amber(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFFE8A55A) else Color(0xFF8B5000)

/** Quiet on purpose: only the outline, icon and heading are coloured. */
@Composable
private fun UnusualCard(
    notes: List<Note>,
    onOpenNight: () -> Unit,
) {
    val amber = amber()
    OutlinedCard(
        onClick = onOpenNight,
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.5.dp, amber),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_info), null, Modifier.size(20.dp), tint = amber)
                Text(stringResource(R.string.unusual_title), style = MaterialTheme.typography.titleMedium, color = amber)
            }
            for (note in notes) Text(noteText(note), style = MaterialTheme.typography.bodyMedium)
            if (notes.any { it.kind != NoteKind.SHORT_NIGHT }) {
                Text(
                    stringResource(R.string.unusual_may_be_ring),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.see_the_night),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun noteText(note: Note): String =
    when (note.kind) {
        NoteKind.RAISED_HEART_RATE -> {
            stringResource(R.string.unusual_raised, note.value.roundToInt(), note.usual?.roundToInt() ?: 0)
        }

        NoteKind.HEART_RATE_SPIKE -> {
            stringResource(R.string.unusual_spike, note.value.roundToInt(), note.usual?.roundToInt() ?: 0)
        }

        NoteKind.LOW_OXYGEN -> {
            stringResource(R.string.unusual_low_oxygen, Tuning.Unusual.LOW_OXYGEN, note.value.roundToInt())
        }

        NoteKind.SHORT_NIGHT -> {
            stringResource(
                R.string.unusual_short,
                durationText(note.value.roundToInt()),
                durationText(
                    (
                        (
                            note.usual
                                ?: 0.0
                        ) -
                            note.value
                    ).roundToInt(),
                ),
            )
        }
    }

@Composable
internal fun scoreDescription(
    kind: ScoreKind,
    score: Score?,
): String =
    score?.let { stringResource(R.string.score_description, stringResource(kind.title), it.value, stringResource(it.band.title)) }
        ?: stringResource(R.string.score_missing, stringResource(kind.title))

private fun Score.part(part: Part) = contributors.firstOrNull { it.part == part }

/** How the value compares: -1 below usual, 0 about usual, 1 above, or null if there's no usual. */
private fun Score.side(
    part: Part,
    least: Double,
): Int? {
    val c = part(part) ?: return null
    val usual = c.usual ?: return null
    val value = c.value ?: return null
    val by = maxOf(usual.spread, least)
    return when {
        value > usual.value + by -> 1
        value < usual.value - by -> -1
        else -> 0
    }
}

@Composable
internal fun readinessWhy(insights: DayInsights): String? {
    val heart =
        when (insights.readiness?.side(Part.OVERNIGHT_HEART_RATE, 0.0)) {
            1 -> R.string.why_heart_higher
            -1 -> R.string.why_heart_lower
            0 -> R.string.why_heart_usual
            else -> null
        }
    val night =
        when (insights.sleep?.side(Part.TIME_ASLEEP, 30.0)) {
            1 -> R.string.why_night_longer
            -1 -> R.string.why_night_shorter
            0 -> R.string.why_night_usual
            else -> null
        }
    return when {
        heart != null && night != null -> stringResource(R.string.why_both, stringResource(heart), stringResource(night))
        heart != null -> stringResource(R.string.why_one, stringResource(heart))
        else -> null
    }
}

@Composable
private fun sleepCaption(insights: DayInsights): String? {
    val sleep = insights.sleep ?: return null
    val minutes = sleep.part(Part.TIME_ASLEEP)?.value?.roundToInt() ?: return null
    val timing =
        when (sleep.side(Part.TIMING, 30.0)) {
            1 -> R.string.timing_later
            -1 -> R.string.timing_earlier
            0 -> R.string.timing_usual
            else -> null
        }
    return timing?.let { stringResource(R.string.sleep_caption, durationText(minutes), stringResource(it)) } ?: durationText(minutes)
}

@Composable
private fun activityCaption(insights: DayInsights): String? {
    val activity = insights.activity ?: return null
    return stringResource(
        when (activity.side(Part.STEPS, 0.0)) {
            1 -> R.string.activity_more
            -1 -> R.string.activity_less
            else -> R.string.activity_usual
        },
    )
}

/** The top of History: average scores for the period shown. */
@Composable
fun PeriodSummary(
    period: PeriodInsights?,
    title: Int,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
    ) {
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row {
                Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.experimental), style = MaterialTheme.typography.labelMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for ((kind, value) in listOf(
                    ScoreKind.READINESS to period?.readiness,
                    ScoreKind.SLEEP to period?.sleep,
                    ScoreKind.ACTIVITY to period?.activity,
                )) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val band = value?.let(Band::of)
                        Dial(
                            value,
                            SMALL_DIAL,
                            9.dp,
                            colors.primaryContainer,
                            MaterialTheme.typography.titleLarge,
                            value?.let {
                                stringResource(
                                    R.string.score_description,
                                    stringResource(kind.title),
                                    it,
                                    stringResource(band!!.title),
                                )
                            }
                                ?: stringResource(R.string.score_missing, stringResource(kind.title)),
                        )
                        Text(stringResource(kind.title), style = MaterialTheme.typography.labelLarge)
                        Text(
                            band?.let { stringResource(it.title) } ?: if (period == null) "" else stringResource(R.string.no_data),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            period?.resilience?.let {
                Text(stringResource(R.string.resilience_is, stringResource(it.title)), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
