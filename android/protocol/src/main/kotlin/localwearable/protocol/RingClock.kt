package localwearable.protocol

import java.time.Instant
import java.time.ZoneOffset

/**
 * Converts between UTC and the ring's clock, which counts local wall-clock seconds.
 *
 * [offset] must be the one sent in the ring's last time sync, not the phone's current one:
 * they differ after travel or a daylight saving change.
 */
public data class RingClock(
    val offset: ZoneOffset,
) {
    internal fun toInstant(ringSeconds: Long): Instant = Instant.ofEpochSecond(ringSeconds - offset.totalSeconds)

    internal fun toRingSeconds(instant: Instant): Long = instant.epochSecond + offset.totalSeconds
}
