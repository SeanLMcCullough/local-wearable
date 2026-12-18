package io.github.seanlmccullough.localwearable

import android.app.Activity
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
import io.github.seanlmccullough.localwearable.ui.ring.RingPose
import io.github.seanlmccullough.localwearable.ui.ring.RingSize
import io.github.seanlmccullough.localwearable.ui.ring.drawRing
import java.io.File

/** Saves every version of the ring drawing as a PNG. Run by scripts/export-ring-images.sh. */
class ExportRingImages : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val folder = File(filesDir, "rings").apply { mkdirs() }
        for (finish in RingFinish.entries) {
            for (ringSize in RingSize.entries) {
                for (pose in RingPose.entries) {
                    val image = ImageBitmap(PIXELS, PIXELS)
                    CanvasDrawScope().draw(
                        Density(1f),
                        LayoutDirection.Ltr,
                        Canvas(image),
                        Size(image.width.toFloat(), image.height.toFloat()),
                    ) {
                        drawRing(finish, ringSize, pose)
                    }
                    val name = listOf(finish, ringSize, pose).joinToString("-") { it.name.lowercase().replace('_', '-') }
                    File(folder, "$name.png").outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
        finish()
    }

    private companion object {
        const val PIXELS = 800
    }
}
