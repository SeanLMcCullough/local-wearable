package io.github.seanlmccullough.localwearable.ui

import android.content.Intent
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanlmccullough.localwearable.WearableApp

class MainActivity : ComponentActivity() {
    /** Set when a check-in reminder opened the app. */
    private var opensCheckIn by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        opensCheckIn = intent?.getBooleanExtra(OPEN_CHECK_IN, false) == true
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
                AppScreen(opensCheckIn = opensCheckIn, onCheckInOpened = { opensCheckIn = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(OPEN_CHECK_IN, false)) opensCheckIn = true
    }
}

/** Marks the intent of a check-in reminder. */
const val OPEN_CHECK_IN = "openCheckIn"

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
