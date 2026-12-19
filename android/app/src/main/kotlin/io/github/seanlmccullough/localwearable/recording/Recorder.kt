package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.sync.RingLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import localwearable.protocol.Command
import localwearable.protocol.Frame
import localwearable.protocol.FrameDecoder
import localwearable.protocol.RingClock
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Where a recording goes. */
interface RecorderOutput {
    suspend fun heartRate(
        at: Instant,
        bpm: Int,
    )

    suspend fun oxygen(
        at: Instant,
        percent: Int,
    )

    suspend fun battery(percent: Int)

    /** The ring gave up on a blood oxygen reading. */
    suspend fun missedOxygen()

    suspend fun connected()

    suspend fun lost()
}

/**
 * Measures heart rate every second, and blood oxygen every [oxygenEvery] if that isn't null, until
 * [until]. Reconnects for as long as it takes, because the ring often drops a connection.
 *
 * Times come from the phone, because measurements carry none and the ring's clock drifts.
 */
class Recorder(
    private val connect: suspend () -> RingLink,
    private val until: Instant,
    private val oxygenEvery: Duration?,
    private val output: RecorderOutput,
    private val now: () -> Instant = Instant::now,
    private val time: TimeSource = TimeSource.Monotonic,
    private val log: (String) -> Unit = {},
) {
    private val decoder = FrameDecoder(RingClock(ZoneOffset.UTC))
    private var oxygenDue = time.markNow() + FIRST_OXYGEN

    private fun isOver() = now() >= until

    suspend fun run() {
        var wait = SHORTEST_WAIT
        while (!isOver()) {
            try {
                connect().use { link ->
                    output.connected()
                    wait = SHORTEST_WAIT
                    follow(link)
                }
            } catch (e: IOException) {
                log("Recording lost the ring: ${e.message}")
                output.lost()
                val left =
                    java.time.Duration
                        .between(now(), until)
                        .seconds
                        .coerceAtLeast(0)
                        .seconds
                delay(minOf(wait, left))
                wait = minOf(wait * 2, LONGEST_WAIT)
            }
        }
    }

    private suspend fun follow(link: RingLink) {
        try {
            link.send(Command.startHeartRate())
            var heartRateAsked = time.markNow()
            var heard = time.markNow()
            var keptAlive = time.markNow()
            var measuring: TimeMark? = null
            while (!isOver()) {
                val frame = nextFrame(link)
                if (frame != null) heard = time.markNow()
                when (frame) {
                    is Frame.LiveHeartRate -> {
                        heartRateAsked = time.markNow()
                        frame.bpm?.let { output.heartRate(now(), it) }
                    }

                    is Frame.Measurement -> {
                        frame.spo2?.let {
                            output.oxygen(now(), it)
                            measuring = finishOxygen(link)
                        }
                    }

                    is Frame.MeasurementComplete -> {
                        // Comes after the result, so if one is still expected there was none.
                        if (measuring != null) {
                            output.missedOxygen()
                            measuring = finishOxygen(link)
                        }
                    }

                    is Frame.Battery -> {
                        output.battery(frame.percent)
                    }

                    else -> {}
                }
                val started = measuring
                when {
                    started != null && started.elapsedNow() > OXYGEN_TIMEOUT -> {
                        output.missedOxygen()
                        measuring = finishOxygen(link)
                    }

                    started == null && oxygenEvery != null && oxygenDue.hasPassedNow() -> {
                        link.send(Command.startMeasurement(Command.Measurement.SPO2))
                        measuring = time.markNow()
                        oxygenDue = time.markNow() + oxygenEvery
                        keptAlive = time.markNow()
                    }

                    // Measuring blood oxygen may have stopped it.
                    started == null && heartRateAsked.elapsedNow() > HEART_RATE_SILENCE -> {
                        link.send(Command.startHeartRate())
                        heartRateAsked = time.markNow()
                        keptAlive = time.markNow()
                    }
                }
                if (heard.elapsedNow() > SILENCE) throw IOException("The ring went quiet")
                if (keptAlive.elapsedNow() > KEEP_ALIVE) {
                    link.send(Command.keepAlive())
                    keptAlive = time.markNow()
                }
            }
        } finally {
            withContext(NonCancellable) {
                try {
                    withTimeoutOrNull(STOP_TIMEOUT) {
                        link.send(Command.stopMeasurement())
                        link.send(Command.stopHeartRate())
                    }
                } catch (_: IOException) {
                    // The link is gone, and the ring stops by itself.
                }
            }
        }
    }

    /**
     * Null if nothing came for a while. Not `withTimeoutOrNull`, which throws away a frame that arrives
     * just as time runs out. With one every second, that would happen all night.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun nextFrame(link: RingLink): Frame? =
        select {
            link.frames.onReceive { decoder.decode(it) }
            onTimeout(TICK) { null }
        }

    private suspend fun finishOxygen(link: RingLink): Nothing? {
        link.send(Command.stopMeasurement())
        return null
    }

    private companion object {
        val TICK = 1.seconds

        /** Lets heart rate settle first. */
        val FIRST_OXYGEN = 20.seconds

        /** Readings take about 20 seconds. */
        val OXYGEN_TIMEOUT = 45.seconds
        val HEART_RATE_SILENCE = 10.seconds
        val SILENCE = 60.seconds

        /** The ring hangs up after about 20 seconds without hearing from the phone. */
        val KEEP_ALIVE = 8.seconds
        val STOP_TIMEOUT = 5.seconds
        val SHORTEST_WAIT = 5.seconds
        val LONGEST_WAIT = 60.seconds
    }
}
