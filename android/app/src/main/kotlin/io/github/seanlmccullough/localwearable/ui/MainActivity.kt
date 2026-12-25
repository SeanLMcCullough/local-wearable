package io.github.seanlmccullough.localwearable.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.WearableApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme { isDark ->
                // The status bar icons follow the app's choice, which may not be the phone's.
                LaunchedEffect(isDark) {
                    val style =
                        if (isDark) {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        }
                    enableEdgeToEdge(style, style)
                }
                AppScreen()
            }
        }
    }
}

/** The wearer's choice of colours and of light or dark, which follow the phone unless changed. */
@Composable
fun AppTheme(content: @Composable (isDark: Boolean) -> Unit) {
    val context = LocalContext.current
    val setting = (context.applicationContext as WearableApp).appearance
    val appearance by setting.appearance.collectAsStateWithLifecycle()
    val isDark = appearance.isDark()
    CompositionLocalProvider(LocalIsDark provides isDark) {
        MaterialTheme(appearance.colors(context, isDark)) { content(isDark) }
    }
}
