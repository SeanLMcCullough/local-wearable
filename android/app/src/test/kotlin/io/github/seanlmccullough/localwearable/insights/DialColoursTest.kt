package io.github.seanlmccullough.localwearable.insights

import androidx.compose.ui.graphics.Color
import io.github.seanlmccullough.localwearable.ui.insights.contrast
import io.github.seanlmccullough.localwearable.ui.insights.fillFor
import io.github.seanlmccullough.localwearable.ui.insights.trackFor
import kotlin.test.Test
import kotlin.test.assertTrue

/** Surfaces, accents and text colours from blue, grey and green phone themes, light and dark. */
class DialColoursTest {
    private data class Theme(
        val surface: Long,
        val accent: Long,
        val content: Long,
    )

    private val themes =
        listOf(
            Theme(0xFFD6E3FF, 0xFF415F91, 0xFF001B3E),
            Theme(0xFF284777, 0xFFAAC7FF, 0xFFD6E3FF),
            Theme(0xFFEDEDF4, 0xFF415F91, 0xFF1A1B20),
            Theme(0xFF1D2024, 0xFFAAC7FF, 0xFFE2E2E9),
            // Grey themes, as on a Nothing phone: the accent is near the card's own colour.
            Theme(0xFFD4D4D4, 0xFFF2F2F2, 0xFF1B1B1B),
            Theme(0xFF474747, 0xFF5E5E5E, 0xFFE2E2E2),
            Theme(0xFF2A2A2A, 0xFFE4E4E4, 0xFFE2E2E2),
            Theme(0xFFE3E3E3, 0xFF5E5E5E, 0xFF1B1B1B),
            Theme(0xFFC8ECCB, 0xFF3A6A40, 0xFF00210A),
        )

    @Test
    fun `the fill always stands out from the card and the track`() {
        for (theme in themes) {
            val surface = Color(theme.surface)
            val fill = fillFor(Color(theme.accent), Color(theme.content), surface)
            val track = trackFor(fill, surface)
            assertTrue(contrast(fill, surface) >= 3f, "fill on $theme: ${contrast(fill, surface)}")
            assertTrue(contrast(fill, track) >= 3f, "fill on track for $theme: ${contrast(fill, track)}")
        }
    }
}
