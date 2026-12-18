package io.github.seanlmccullough.localwearable.sync

import android.content.Context
import androidx.work.WorkerParameters
import io.github.seanlmccullough.localwearable.data.Ring
import java.time.Instant

class MeasureWorker(
    context: Context,
    parameters: WorkerParameters,
) : RingWorker(context, parameters, "Measurement") {
    override suspend fun work(
        ring: Ring,
        link: RingLink,
    ): String? {
        val readings = MeasureSession(link, ring, Instant::now).run()
        app.dao.save(ring, readings)
        return if (readings.isEmpty()) "The ring couldn't get a reading. Keep your hand still and try again." else null
    }

    companion object {
        const val NOW = "measure-now"

        fun measureNow(context: Context) = startNow(context, NOW, MeasureWorker::class.java)
    }
}
