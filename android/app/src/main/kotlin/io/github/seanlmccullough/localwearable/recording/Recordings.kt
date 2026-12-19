package io.github.seanlmccullough.localwearable.recording

import android.content.Context
import android.content.Intent
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WearableDao
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import kotlin.math.abs
import kotlin.time.Duration

/** The newest values from the recording under way. */
data class Live(
    val recording: Long,
    val isConnected: Boolean = false,
    val heartRate: Sample? = null,
    val oxygen: Sample? = null,
)

/** Starts, stops and tidies up recordings. [RecordingService] does the measuring. */
class Recordings(
    private val context: Context,
    val dao: RecordingDao,
    private val readings: WearableDao,
    private val log: (String) -> Unit,
) {
    private val _live = MutableStateFlow<Live?>(null)

    /** Null unless this process is measuring. */
    val live = _live.asStateFlow()

    /** Does nothing if one is already running. */
    suspend fun start(
        kind: RecordingKind,
        length: Duration,
        oxygenEvery: Duration?,
        activity: String? = null,
    ) {
        val ring = readings.ring() ?: return
        if (dao.running() != null) return
        val now = Instant.now().epochSecond
        dao.add(
            Recording(
                ring = ring.id,
                kind = kind,
                startedAt = now,
                plannedUntil = now + length.inWholeSeconds,
                oxygenEvery = oxygenEvery?.inWholeSeconds?.toInt() ?: 0,
                activity = activity,
            ),
        )
        startService()
    }

    private fun startService() {
        context.startForegroundService(Intent(context, RecordingService::class.java))
    }

    fun stop() {
        context.startService(Intent(context, RecordingService::class.java).setAction(RecordingService.STOP))
    }

    /**
     * Picks up after Android ended the app or the phone restarted. Returns whether a recording is
     * still going, in which case nothing else may use the ring.
     */
    suspend fun resume(): Boolean {
        val running = dao.running() ?: return false
        if (_live.value != null) return true
        if (Instant.now().epochSecond >= running.plannedUntil) {
            finish(running.id)
            return false
        }
        try {
            startService()
        } catch (e: IllegalStateException) {
            // Android sometimes forbids this in the background. Opening the app tries again.
            log("Couldn't resume the recording: ${e.message}")
        }
        return true
    }

    /** Ends at the last thing measured if that was long ago, so a dead phone isn't counted as a long night. */
    suspend fun finish(id: Long) {
        val recording = dao.find(id)?.takeIf { it.endedAt == null } ?: return
        val now = Instant.now().epochSecond
        val lastMeasured = dao.lastMinute(id)?.let { (it + 1) * 60 } ?: recording.startedAt
        val ended = if (now - lastMeasured > ABANDONED_AFTER) lastMeasured else now
        dao.end(id, ended.coerceIn(recording.startedAt, recording.plannedUntil))
        log("Recording finished")
    }

    internal fun begin(id: Long) {
        _live.value = Live(id)
    }

    internal fun show(change: (Live) -> Live) = _live.update { it?.let(change) }

    internal fun end() {
        _live.value = null
    }

    /**
     * Gives everyday charts a summary of finished recordings, where the ring didn't log by itself
     * meanwhile. Call after a complete sync, which shows what it did log.
     */
    suspend fun mergeFinished(
        syncedAt: Long,
        battery: Int?,
    ) {
        for (recording in dao.notMerged()) {
            val ended = recording.endedAt ?: continue
            if (syncedAt < ended) continue
            // The ring only says how full it is when connecting, so this is the first chance to know.
            if (battery != null && syncedAt - ended < RECENT) dao.setBattery(recording.id, battery)
            val minutes = dao.minutes(recording.id)
            for (metric in listOf(Metric.HEART_RATE, Metric.BLOOD_OXYGEN)) {
                val every = everydayGap(recording.kind, metric)
                val logged = readings.readings(metric, recording.startedAt - every, ended + every).map { it.at }
                readings.addMissing(
                    summarised(minutes.samples(metric), every)
                        .filter { sample -> logged.none { abs(it - sample.at) < every } }
                        .map { Reading(recording.ring, metric, it.at, it.value) },
                )
            }
            dao.setMerged(recording.id)
        }
    }

    private companion object {
        const val ABANDONED_AFTER = 600L
        const val RECENT = 1800L
    }
}

/** Seconds between everyday readings made from a recording. Exercise needs more, to estimate energy well. */
private fun everydayGap(
    kind: RecordingKind,
    metric: Metric,
): Long =
    when {
        metric == Metric.BLOOD_OXYGEN -> 30 * 60L
        kind == RecordingKind.EXERCISE -> 60L
        else -> 5 * 60L
    }

/** The middle value of each stretch of [seconds], at its start. */
internal fun summarised(
    samples: List<Sample>,
    seconds: Long,
): List<Sample> =
    samples.groupBy { it.at / seconds }.map { (slot, some) -> Sample(slot * seconds, some.map { it.value }.sorted()[some.size / 2]) }
