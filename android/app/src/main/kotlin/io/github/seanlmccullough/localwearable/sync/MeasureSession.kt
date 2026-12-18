package io.github.seanlmccullough.localwearable.sync

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import localwearable.protocol.Command
import localwearable.protocol.Frame
import localwearable.protocol.FrameDecoder
import localwearable.protocol.RingClock
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Takes one live blood oxygen reading, which takes the ring about 20 seconds. */
class MeasureSession(
    private val link: RingLink,
    private val ring: Ring,
    private val now: () -> Instant,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    // Measurements carry no ring time, so the offset doesn't matter.
    private val decoder = FrameDecoder(RingClock(ZoneOffset.UTC))

    /** Empty if the ring couldn't get a reading. */
    suspend fun run(): List<Reading> {
        withTimeoutOrNull(STATUS_TIMEOUT) {
            while (receive() !is Frame.Battery) continue
        }
        try {
            link.send(Command.startMeasurement(Command.Measurement.SPO2))
            val result = withTimeoutOrNull(MEASURE_TIMEOUT) { awaitResult() } ?: return emptyList()
            val at = now().epochSecond
            return listOfNotNull(
                result.spo2?.let { Reading(ring.id, Metric.BLOOD_OXYGEN, at, it) },
                result.bpm?.let { Reading(ring.id, Metric.HEART_RATE, at, it) },
            )
        } finally {
            withContext(NonCancellable) {
                try {
                    link.send(Command.stopMeasurement())
                } catch (_: IOException) {
                    // The link is gone, and the ring stops by itself.
                }
            }
        }
    }

    private suspend fun awaitResult(): Frame.Measurement {
        var keptAlive = time.markNow()
        while (true) {
            val frame = withTimeoutOrNull(KEEP_ALIVE) { receive() }
            if (frame is Frame.Measurement && frame.spo2 != null) return frame
            if (keptAlive.elapsedNow() >= KEEP_ALIVE) {
                link.send(Command.keepAlive())
                keptAlive = time.markNow()
            }
        }
    }

    private suspend fun receive() = decoder.decode(link.frames.receive())

    private companion object {
        val STATUS_TIMEOUT = 5.seconds
        val MEASURE_TIMEOUT = 60.seconds

        /** The ring hangs up after about 20 seconds without hearing from the phone. */
        val KEEP_ALIVE = 8.seconds
    }
}
