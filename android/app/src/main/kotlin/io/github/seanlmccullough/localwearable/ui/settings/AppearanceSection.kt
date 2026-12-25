package io.github.seanlmccullough.localwearable.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.ui.Appearance
import io.github.seanlmccullough.localwearable.ui.Brightness
import io.github.seanlmccullough.localwearable.ui.Palette

@Composable
internal fun AppearanceSection(
    appearance: Appearance,
    onChange: (Appearance) -> Unit,
) {
    Text(stringResource(R.string.appearance_mode), style = MaterialTheme.typography.titleMedium)
    Choice(
        listOf(
            Brightness.SYSTEM to R.string.appearance_system,
            Brightness.LIGHT to R.string.appearance_light,
            Brightness.DARK to R.string.appearance_dark,
        ),
        appearance.brightness,
    ) { onChange(appearance.copy(brightness = it)) }
    Text(stringResource(R.string.appearance_colours), style = MaterialTheme.typography.titleMedium)
    Choice(listOf(Palette.PHONE to R.string.appearance_phone_colours, Palette.APP to R.string.appearance_app_colours), appearance.palette) {
        onChange(appearance.copy(palette = it))
    }
    Text(
        stringResource(R.string.appearance_colours_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun appearanceStatus(appearance: Appearance): String {
    val mode =
        when (appearance.brightness) {
            Brightness.SYSTEM -> R.string.appearance_system
            Brightness.LIGHT -> R.string.appearance_light
            Brightness.DARK -> R.string.appearance_dark
        }
    val colours = if (appearance.palette == Palette.PHONE) R.string.appearance_phone_colours else R.string.appearance_app_colours
    return stringResource(R.string.appearance_status, stringResource(mode), stringResource(colours))
}
