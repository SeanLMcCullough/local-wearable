package io.github.seanlmccullough.localwearable.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the colours come from. */
enum class Palette {
    /** Picked by the phone from the wallpaper and theme. */
    PHONE,

    /** The app's own blue, the same on every phone. */
    APP,
}

enum class Brightness {
    SYSTEM,
    LIGHT,
    DARK,
}

data class Appearance(
    val palette: Palette = Palette.PHONE,
    val brightness: Brightness = Brightness.SYSTEM,
)

/** The wearer's choice of colours and of light or dark, which follow the phone until changed. */
class AppearanceSetting(
    context: Context,
) {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val _appearance =
        MutableStateFlow(
            Appearance(
                palette = preferences.getString(PALETTE, null)?.let { runCatching { Palette.valueOf(it) }.getOrNull() } ?: Palette.PHONE,
                brightness =
                    preferences
                        .getString(
                            BRIGHTNESS,
                            null,
                        )?.let { runCatching { Brightness.valueOf(it) }.getOrNull() } ?: Brightness.SYSTEM,
            ),
        )
    val appearance = _appearance.asStateFlow()

    fun set(appearance: Appearance) {
        preferences.edit {
            putString(PALETTE, appearance.palette.name)
            putString(BRIGHTNESS, appearance.brightness.name)
        }
        _appearance.value = appearance
    }

    private companion object {
        const val PALETTE = "palette"
        const val BRIGHTNESS = "brightness"
    }
}

/** Whether the app is showing its dark colours, which may differ from the phone's setting. */
val LocalIsDark = staticCompositionLocalOf { false }

@Composable
internal fun Appearance.isDark(): Boolean =
    when (brightness) {
        Brightness.SYSTEM -> isSystemInDarkTheme()
        Brightness.LIGHT -> false
        Brightness.DARK -> true
    }

internal fun Appearance.colors(
    context: Context,
    isDark: Boolean,
): ColorScheme =
    when (palette) {
        Palette.PHONE -> if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        Palette.APP -> if (isDark) APP_DARK else APP_LIGHT
    }

/** Material 3 tones from the blue 0xFF415F91, the colours the insight dials were checked against. */
private val APP_LIGHT =
    lightColorScheme(
        primary = Color(0xFF415F91),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD6E3FF),
        onPrimaryContainer = Color(0xFF284777),
        inversePrimary = Color(0xFFAAC7FF),
        secondary = Color(0xFF565F71),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDAE2F9),
        onSecondaryContainer = Color(0xFF3E4759),
        tertiary = Color(0xFF705575),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFAD8FD),
        onTertiaryContainer = Color(0xFF573E5C),
        background = Color(0xFFF9F9FF),
        onBackground = Color(0xFF191C20),
        surface = Color(0xFFF9F9FF),
        onSurface = Color(0xFF191C20),
        surfaceVariant = Color(0xFFE0E2EC),
        onSurfaceVariant = Color(0xFF44474E),
        surfaceTint = Color(0xFF415F91),
        inverseSurface = Color(0xFF2E3036),
        inverseOnSurface = Color(0xFFF0F0F7),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        outline = Color(0xFF74777F),
        outlineVariant = Color(0xFFC4C6D0),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFF9F9FF),
        surfaceDim = Color(0xFFD9D9E0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF3F3FA),
        surfaceContainer = Color(0xFFEDEDF4),
        surfaceContainerHigh = Color(0xFFE7E8EE),
        surfaceContainerHighest = Color(0xFFE2E2E9),
    )

private val APP_DARK =
    darkColorScheme(
        primary = Color(0xFFAAC7FF),
        onPrimary = Color(0xFF0A305F),
        primaryContainer = Color(0xFF284777),
        onPrimaryContainer = Color(0xFFD6E3FF),
        inversePrimary = Color(0xFF415F91),
        secondary = Color(0xFFBEC6DC),
        onSecondary = Color(0xFF283141),
        secondaryContainer = Color(0xFF3E4759),
        onSecondaryContainer = Color(0xFFDAE2F9),
        tertiary = Color(0xFFDDBCE0),
        onTertiary = Color(0xFF3F2844),
        tertiaryContainer = Color(0xFF573E5C),
        onTertiaryContainer = Color(0xFFFAD8FD),
        background = Color(0xFF111318),
        onBackground = Color(0xFFE2E2E9),
        surface = Color(0xFF111318),
        onSurface = Color(0xFFE2E2E9),
        surfaceVariant = Color(0xFF44474E),
        onSurfaceVariant = Color(0xFFC4C6D0),
        surfaceTint = Color(0xFFAAC7FF),
        inverseSurface = Color(0xFFE2E2E9),
        inverseOnSurface = Color(0xFF2E3036),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8E9099),
        outlineVariant = Color(0xFF44474E),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF37393E),
        surfaceDim = Color(0xFF111318),
        surfaceContainerLowest = Color(0xFF0C0E13),
        surfaceContainerLow = Color(0xFF191C20),
        surfaceContainer = Color(0xFF1D2024),
        surfaceContainerHigh = Color(0xFF282A2F),
        surfaceContainerHighest = Color(0xFF33353A),
    )
