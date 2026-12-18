package io.github.seanlmccullough.localwearable

import android.app.Activity
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
import io.github.seanlmccullough.localwearable.ui.ring.RingPose
import io.github.seanlmccullough.localwearable.ui.ring.RingSize
import io.github.seanlmccullough.localwearable.ui.ring.drawRing
import java.io.File

/** Saves every version of the ring drawing, and the logos made from it, as PNGs. Run by scripts/export-ring-images.sh. */
class ExportRingImages : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        for (finish in RingFinish.entries) {
            for (ringSize in RingSize.entries) {
                for (pose in RingPose.entries) {
                    val name = listOf(finish, ringSize, pose).joinToString("-") { it.name.lowercase().replace('_', '-') }
                    save("rings/$name.png", pixels = 800) { drawRing(finish, ringSize, pose) }
                }
            }
        }
        // The large ring, because it fills its area.
        val logo: DrawScope.() -> Unit = { drawRing(RingFinish.SILVER, RingSize.LARGE, RingPose.STANDING) }
        save("logo/icon.png", pixels = 256, logo)
        save("logo/icon@2x.png", pixels = 512, logo)
        // Launchers crop the outer third of an icon's foreground.
        save("logo/launcher.png", pixels = 432) { scale(0.56f) { logo() } }
        File(filesDir, "export/done").createNewFile()
        finish()
    }

    private fun save(
        path: String,
        pixels: Int,
        draw: DrawScope.() -> Unit,
    ) {
        val image = ImageBitmap(pixels, pixels)
        val area = Size(pixels.toFloat(), pixels.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), area, draw)
        val file = File(filesDir, "export/$path").apply { parentFile?.mkdirs() }
        file.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
