package io.github.seanlmccullough.localwearable.sync

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.withTimeoutOrNull
import localwearable.protocol.Command
import localwearable.protocol.Frame
import localwearable.protocol.FrameDecoder
import localwearable.protocol.HistorySync
import localwearable.protocol.HistorySync.Action
import localwearable.protocol.RingClock
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration

/** What one sync learned. When [error] is set, [readings] holds whatever arrived before it. */
data class SyncResult(
    val ring: Ring,
    val readings: List<Reading>,
    val error: String?,
    /** The ring has more heart rate today than it can send, so new readings only appear after midnight. */
    val isPastLimit: Boolean = false,
)

/** One sync over an open link. Does no storage, so it can be tested with a fake ring. */
class RingSession(
    private val link: RingLink,
    private val ring: Ring,
    private val lastHeartRate: Instant?,
    private val now: Instant,
    private val zone: ZoneId,
    private val log: (String) -> Unit,
) {
    private val phoneOffset: ZoneOffset = zone.rules.getOffset(now).let(::wholeHours)
    private var ringOffset = ring.clockOffsetSeconds?.let(ZoneOffset::ofTotalSeconds) ?: phoneOffset
    private var firmware = ring.firmware
    private var battery = ring.batteryPercent
    private var heartRateSetTo = ring.heartRateSetTo
    private var heartRateSetAt = ring.heartRateSetAt
    private val history = HistorySync(daysToRead(), now)

    suspend fun run(): SyncResult {
        val error =
            try {
                exchange()
                if (history.incompleteHeartRateDays.isEmpty()) null else "The ring stopped sending partway through"
            } catch (e: IOException) {
                e.message ?: "The ring disconnected"
            }
        log(
            "Received ${history.heartRate.size} heart rate, ${history.steps.size} step and ${history.sleep.size} sleep blocks; " +
                "incomplete days ${history.incompleteHeartRateDays}, over the ring's limit ${history.limitedHeartRateDays}",
        )
        return SyncResult(
            ring.copy(
                firmware = firmware,
                batteryPercent = battery,
                clockOffsetSeconds = ringOffset.totalSeconds,
                heartRateSetTo = heartRateSetTo,
                heartRateSetAt = heartRateSetAt,
                lastSyncedAt = if (error == null) now.epochSecond else ring.lastSyncedAt,
            ),
            readings(),
            error,
            isPastLimit = 0 in history.limitedHeartRateDays,
        )
    }

    private suspend fun exchange() {
        val ringTime = readStatus()
        val drift = Duration.between(now, ringTime).abs()
        log("Firmware $firmware, battery $battery%, clock $ringTime read at offset $ringOffset")
        // Days are counted back from the ring's own date, so a badly wrong clock is fixed first.
        // Otherwise history is read before changing the clock, while the old offset still applies.
        val clockWasWrong = drift > WRONG_CLOCK
        if (clockWasWrong) setClock()
        readHistory()
        if (!clockWasWrong && (drift > MAX_DRIFT || ringOffset != phoneOffset || ring.clockOffsetSeconds == null)) {
            setClock()
        }
        val newest = listOfNotNull(lastHeartRate, history.heartRate.maxOfOrNull { it.start }).maxOrNull()
        // Past its daily limit the ring still logs, but can't send the newest readings.
        val isLimited = 0 in history.limitedHeartRateDays
        val hasStopped = !isLimited && (newest == null || newest < now - LOGGING_OVERDUE)
        // Sent only when needed, because it also starts a live reading.
        val reason =
            when {
                hasStopped -> "the ring had stopped logging"
                heartRateSetTo != ring.heartRateEvery -> "the pace changed"
                isOffPace(startsSinceSet(), ring.heartRateEvery) -> "readings were off pace"
                else -> null
            }
        reason?.let { setLogging(it) }
    }

    /** Reads the burst the ring sends on connecting, and returns the ring's time. */
    private suspend fun readStatus(): Instant {
        var ringTime: Instant? = null
        withTimeoutOrNull(STATUS_TIMEOUT) {
            do {
                val frame = receive()
                when (frame) {
                    is Frame.Status -> firmware = frame.firmware
                    is Frame.Activity -> ringTime = frame.at
                    is Frame.Battery -> battery = frame.percent
                    else -> Unit
                }
            } while (frame !is Frame.Battery)
        }
        return ringTime ?: throw IOException("The ring didn't report its status")
    }

    private fun startsSinceSet(): List<Instant> {
        val setAt = heartRateSetAt?.let(Instant::ofEpochSecond) ?: return emptyList()
        return history.heartRate
            .map { it.start }
            .filter { it > setAt }
            .sorted()
    }

    /** A ring that doesn't take the setting can still be read, so that doesn't fail the sync. */
    private suspend fun setLogging(reason: String) {
        val command = Command.autoLogging(enabled = true, cadenceMinutes = ring.heartRateEvery)
        if (isConfirmed(command, opcode = 0x19)) {
            heartRateSetTo = ring.heartRateEvery
            heartRateSetAt = now.epochSecond
            log("Heart rate set to every ${ring.heartRateEvery} minutes, because $reason")
        } else {
            log("The ring didn't confirm heart rate every ${ring.heartRateEvery} minutes")
        }
    }

    private suspend fun setClock() {
        val command = Command.timeSync(Instant.now(), RingClock(phoneOffset))
        if (!isConfirmed(command, opcode = 0x01)) throw IOException("The ring didn't confirm a setting")
        ringOffset = phoneOffset
    }

    private suspend fun isConfirmed(
        command: Command,
        opcode: Int,
    ): Boolean {
        log("Sending $command")
        link.send(command)
        return withTimeoutOrNull(CONFIRM_TIMEOUT) {
            do {
                val frame = receive()
            } while (frame != Frame.Accepted(opcode))
            true
        } ?: false
    }

    private suspend fun readHistory() {
        var action = history.start()
        var quietAfter = 0.seconds
        log("Reading history for days ${daysToRead()}")
        while (action != Action.Finished) {
            when (val step = action) {
                is Action.Send -> {
                    link.send(step.command)
                    quietAfter = step.quietAfter.toKotlinDuration()
                }

                is Action.AlmostDone -> {
                    quietAfter = step.quietAfter.toKotlinDuration()
                }

                else -> {}
            }
            action = withTimeoutOrNull(quietAfter) { nextAction() } ?: history.onQuiet()
        }
    }

    private suspend fun nextAction(): Action {
        while (true) {
            val action = history.onFrame(receive())
            if (action != Action.Ignore) return action
        }
    }

    private suspend fun receive(): Frame =
        FrameDecoder(RingClock(ringOffset)).decode(link.frames.receive()).also {
            if (it is Frame.Unknown) log("Unrecognised frame ${it.hex}")
        }

    private fun daysToRead(): IntRange {
        // Nothing from before a borrowed ring was added is kept, so it isn't worth reading.
        val lastSync = (ring.lastSyncedAt ?: ring.since)?.let(Instant::ofEpochSecond) ?: return 0..OLDEST_DAY
        val days = ChronoUnit.DAYS.between(lastSync.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate())
        return 0..days.coerceIn(0, OLDEST_DAY.toLong()).toInt()
    }

    private fun readings(): List<Reading> {
        // A ring whose clock was never set can hold readings from the distant past.
        val oldest = now - Duration.ofDays(OLDEST_DAY + 2L)

        fun reading(
            metric: Metric,
            at: Instant,
            value: Int,
        ) = Reading(ring.id, metric, at.epochSecond, value).takeIf { at in oldest..now }

        return history.heartRate.mapNotNull { block ->
            block.bpm?.let { reading(Metric.HEART_RATE, block.start, it) }
        } +
            history.steps.flatMap { block ->
                block.finishedMinutes(now).filterValues { it > 0 }.mapNotNull { (at, count) ->
                    reading(Metric.STEPS, at, count)
                }
            } +
            history.sleep.flatMap { block ->
                block.stages.mapIndexedNotNull { minute, stage ->
                    reading(Metric.SLEEP_STAGE, block.start + Duration.ofMinutes(minute.toLong()), stage.code)
                }
            }
    }

    private companion object {
        const val OLDEST_DAY = 6
        val WRONG_CLOCK: Duration = Duration.ofMinutes(5)
        val MAX_DRIFT: Duration = Duration.ofSeconds(30)
        val LOGGING_OVERDUE: Duration = Duration.ofMinutes(20)
        val STATUS_TIMEOUT = 10.seconds
        val CONFIRM_TIMEOUT = 5.seconds

        /**
         * The ring is only known to accept whole hours. In a part-hour zone its clock runs up to
         * 45 minutes slow, but stored times stay correct because the same offset is used to read it.
         */
        fun wholeHours(offset: ZoneOffset): ZoneOffset = ZoneOffset.ofHours(Math.floorDiv(offset.totalSeconds, 3600))
    }
}
