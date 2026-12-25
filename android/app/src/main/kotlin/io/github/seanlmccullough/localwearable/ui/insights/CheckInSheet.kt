package io.github.seanlmccullough.localwearable.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.CheckIn
import io.github.seanlmccullough.localwearable.data.CheckInTag

/** One question, with its five answers worst first. Answers are words, not numbers, to avoid rating habits. */
internal class Question(
    val text: Int,
    val answers: List<Int>,
)

internal val QUESTIONS =
    listOf(
        Question(
            R.string.q_refreshing,
            listOf(R.string.a_not_at_all, R.string.a_a_little, R.string.a_somewhat, R.string.a_quite, R.string.a_very),
        ),
        Question(R.string.q_energy, listOf(R.string.a_none, R.string.a_a_little, R.string.a_some, R.string.a_a_lot, R.string.a_plenty)),
        Question(
            R.string.q_tense,
            listOf(R.string.a_very, R.string.a_quite, R.string.a_somewhat, R.string.a_a_little, R.string.a_not_at_all),
        ),
        Question(
            R.string.q_sore,
            listOf(R.string.a_very, R.string.a_quite, R.string.a_somewhat, R.string.a_a_little, R.string.a_not_at_all),
        ),
        Question(
            R.string.q_demanding,
            listOf(R.string.a_not_at_all, R.string.a_barely, R.string.a_somewhat, R.string.a_well, R.string.a_very_well),
        ),
    )

internal val CheckInTag.title: Int
    get() =
        when (this) {
            CheckInTag.ALCOHOL -> R.string.tag_alcohol
            CheckInTag.LATE_NIGHT -> R.string.tag_late_night
            CheckInTag.LATE_CAFFEINE -> R.string.tag_late_caffeine
            CheckInTag.HARD_EXERCISE -> R.string.tag_hard_exercise
            CheckInTag.TRAVEL -> R.string.tag_travel
            CheckInTag.FEELING_ILL -> R.string.tag_feeling_ill
        }

/** What the thank-you says, once saved. */
data class CheckInResult(
    val count: Int,
    /** -1 if the wearer felt less ready than Readiness said, 1 if more, 0 if about the same, null without a score. */
    val comparedWithScore: Int?,
    /** Whether this changed today's earlier check-in rather than adding one. */
    val isEdit: Boolean = false,
)

/**
 * The morning check-in: five questions in words, then anything that may explain the day.
 *
 * @param onSave answers 1 to 5, in the order of [QUESTIONS]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInSheet(
    /** Today's check-in so far, shown for editing, or null for a new one. */
    earlier: CheckIn?,
    result: CheckInResult?,
    onSave: (List<Int>, Set<CheckInTag>) -> Unit,
    onClose: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = state) {
        if (result == null) Questions(earlier, onSave, onClose) else Thanks(result, onClose)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Questions(
    earlier: CheckIn?,
    onSave: (List<Int>, Set<CheckInTag>) -> Unit,
    onClose: () -> Unit,
) {
    val answers =
        rememberSaveable(earlier?.at) {
            mutableStateListOf<Int>().apply {
                addAll(earlier?.let { listOf(it.refreshing, it.energy, it.calm, it.comfort, it.capable) } ?: List(QUESTIONS.size) { 0 })
            }
        }
    var tags by rememberSaveable(earlier?.at) { mutableStateOf(earlier?.tagSet?.map { it.name } ?: emptyList()) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                stringResource(if (earlier == null) R.string.check_in_title else R.string.check_in_edit_title),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(R.string.check_in_time),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        QUESTIONS.forEachIndexed { i, question ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(question.text), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    question.answers.forEachIndexed { k, answer ->
                        Answer(stringResource(answer), answers[i] == k + 1, Modifier.weight(1f)) { answers[i] = k + 1 }
                    }
                }
            }
        }
        Text(stringResource(R.string.check_in_tags), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (tag in CheckInTag.entries) {
                val isOn = tag.name in tags
                FilterChip(isOn, { tags = if (isOn) tags - tag.name else tags + tag.name }, label = { Text(stringResource(tag.title)) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClose) { Text(stringResource(R.string.not_now)) }
            Button(
                { onSave(answers.toList(), tags.mapNotNull { name -> CheckInTag.entries.firstOrNull { it.name == name } }.toSet()) },
                enabled = answers.all { it > 0 },
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun Answer(
    text: String,
    isChosen: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val body =
        @Composable {
            Text(
                text,
                Modifier.fillMaxWidth().padding(2.dp, 6.dp),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
        }
    val chosen = Modifier.selectable(isChosen, role = Role.RadioButton, onClick = onChoose)
    if (isChosen) {
        Surface(
            modifier.heightIn(min = 48.dp).then(chosen),
            shape = shape,
            color = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
        ) {
            Column(verticalArrangement = Arrangement.Center) { body() }
        }
    } else {
        OutlinedCard(modifier.heightIn(min = 48.dp).then(chosen), shape = shape) {
            Column(Modifier.heightIn(min = 46.dp), verticalArrangement = Arrangement.Center) { body() }
        }
    }
}

@Composable
private fun Thanks(
    result: CheckInResult,
    onClose: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp, 8.dp, 24.dp, 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_check_circle), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(if (result.isEdit) R.string.check_in_updated else R.string.check_in_thanks),
            style = MaterialTheme.typography.headlineSmall,
        )
        val comparison =
            when (result.comparedWithScore) {
                -1 -> R.string.check_in_felt_less
                1 -> R.string.check_in_felt_more
                0 -> R.string.check_in_felt_same
                else -> R.string.check_in_no_score
            }
        Text(
            (if (result.isEdit) "" else pluralStringResource(R.plurals.check_in_count_plural, result.count, result.count) + " ") +
                stringResource(comparison),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClose) { Text(stringResource(R.string.done)) }
    }
}
