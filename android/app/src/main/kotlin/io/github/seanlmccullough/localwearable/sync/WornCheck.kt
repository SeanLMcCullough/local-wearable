package io.github.seanlmccullough.localwearable.sync

import kotlinx.coroutines.withTimeoutOrNull
import localwearable.protocol.Command
import localwearable.protocol.Frame
import localwearable.protocol.FrameDecoder
import localwearable.protocol.PLAUSIBLE_BPM
import localwearable.protocol.RingClock
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds

/** What a short live reading says about where the ring is. The ring itself can't tell charging from a table. */
data class BatteryCheck(
    /** True if it read a pulse, false if it only warmed up, null if it didn't answer. */
    val isWorn: Boolean?,
    /** The level rose since the last sync, which only happens on the charger. */
    val isCharging: Boolean,
)

/**
 * Starts a live heart rate and waits up to [timeout] for a real pulse, then stops it. On a finger the
 * ring reads one within a few seconds. Off a finger it only sends empty readings while warming up.
 */
suspend fun isWorn(
    link: RingLink,
    timeoutSeconds: Int = 15,
): Boolean? {
    val decoder = FrameDecoder(RingClock(ZoneOffset.UTC))
    var heard = false
    link.send(Command.startHeartRate())
    try {
        val pulse =
            withTimeoutOrNull(timeoutSeconds.seconds) {
                while (true) {
                    val frame = decoder.decode(link.frames.receive())
                    if (frame is Frame.LiveHeartRate) {
                        heard = true
                        if (frame.bpm in PLAUSIBLE_BPM) return@withTimeoutOrNull true
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        return pulse ?: if (heard) false else null
    } finally {
        link.send(Command.stopHeartRate())
    }
}
