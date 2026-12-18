package io.github.seanlmccullough.localwearable.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.energy.Profile
import io.github.seanlmccullough.localwearable.energy.Sex
import java.time.LocalDate

private val HEIGHTS_CM = 100..250
private val WEIGHTS_KG = 25..350

private fun String.isIn(allowed: IntRange) = toIntOrNull()?.let { it in allowed } == true

@Composable
internal fun ProfileForm(
    saved: Profile?,
    onSave: (Profile) -> Unit,
) {
    var birthYear by rememberSaveable(saved) { mutableStateOf(saved?.birthYear?.toString().orEmpty()) }
    var height by rememberSaveable(saved) { mutableStateOf(saved?.heightCm?.toString().orEmpty()) }
    var weight by rememberSaveable(saved) { mutableStateOf(saved?.weightKg?.toString().orEmpty()) }
    var sex by rememberSaveable(saved) { mutableStateOf(saved?.sex ?: Sex.UNSPECIFIED) }
    var unit by rememberSaveable(saved) { mutableStateOf(saved?.unit ?: EnergyUnit.KILOJOULES) }

    val thisYear = LocalDate.now().year
    val years = thisYear - 110..thisYear - 13
    val typed =
        if (birthYear.isIn(years) && height.isIn(HEIGHTS_CM) && weight.isIn(WEIGHTS_KG)) {
            Profile(birthYear.toInt(), height.toInt(), weight.toInt(), sex, unit)
        } else {
            null
        }

    Text(stringResource(R.string.profile_help))
    NumberField(R.string.birth_year, birthYear, years) { birthYear = it }
    NumberField(R.string.height_cm, height, HEIGHTS_CM) { height = it }
    NumberField(R.string.weight_kg, weight, WEIGHTS_KG) { weight = it }
    Text(stringResource(R.string.sex), style = MaterialTheme.typography.labelLarge)
    Choice(
        listOf(Sex.FEMALE to R.string.female, Sex.MALE to R.string.male, Sex.UNSPECIFIED to R.string.sex_average),
        sex,
    ) { sex = it }
    Text(stringResource(R.string.sex_help), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.energy_unit), style = MaterialTheme.typography.labelLarge)
    Choice(listOf(EnergyUnit.KILOJOULES to R.string.kilojoules, EnergyUnit.CALORIES to R.string.calories), unit) { unit = it }
    val isSaved = typed != null && typed == saved
    Button(onClick = { typed?.let(onSave) }, enabled = typed != null && !isSaved) {
        Text(stringResource(if (isSaved) R.string.saved else R.string.save))
    }
}

@Composable
private fun NumberField(
    label: Int,
    value: String,
    allowed: IntRange,
    onChange: (String) -> Unit,
) {
    val longest = allowed.last.toString().length
    // Not flagged while still being typed.
    val isWrong = value.length == longest && !value.isIn(allowed)
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter(Char::isDigit).take(longest)) },
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = isWrong,
        supportingText =
            if (isWrong) {
                { Text(stringResource(R.string.allowed_range, allowed.first, allowed.last)) }
            } else {
                null
            },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun <T : Any> Choice(
    options: List<Pair<T, Int>>,
    selected: T?,
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (option, label) ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(stringResource(label)) }
        }
    }
}
