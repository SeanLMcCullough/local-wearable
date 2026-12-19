package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.data.Metric
import java.time.Instant

/** Collects samples into minutes, and saves them often enough that a crash loses only seconds. */
class MinuteWriter(
    private val recording: Long,
    private val load: suspend (Metric, Long) -> RecordingMinute?,
    private val save: suspend (List<RecordingMinute>) -> Unit,
) {
    private val open = mutableMapOf<Metric, RecordingMinute>()
    private var savedAt = 0L

    suspend fun add(
        metric: Metric,
        at: Instant,
        value: Int,
    ) {
        val second = at.epochSecond
        val minute = second / 60
        if (open[metric]?.minute != minute) {
            flush(second)
            // Already there if the app was restarted within this minute.
            open[metric] = load(metric, minute) ?: RecordingMinute(recording, metric, minute, ByteArray(60))
        }
        open.getValue(metric).values[(second % 60).toInt()] = value.coerceIn(1, 255).toByte()
        if (second - savedAt >= SAVE_EVERY) flush(second)
    }

    suspend fun flush(now: Long = 0) {
        if (open.isNotEmpty()) save(open.values.toList())
        savedAt = now
    }

    private companion object {
        const val SAVE_EVERY = 10
    }
}
