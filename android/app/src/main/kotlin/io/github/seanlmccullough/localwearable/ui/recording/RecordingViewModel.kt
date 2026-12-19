package io.github.seanlmccullough.localwearable.ui.recording

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.debug.shareFile
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.nightIn
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.RecordingKind
import io.github.seanlmccullough.localwearable.recording.SleepReport
import io.github.seanlmccullough.localwearable.recording.sleepReport
import io.github.seanlmccullough.localwearable.recording.writeCsv
import io.github.seanlmccullough.localwearable.recording.writePdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Duration

data class LoadedReport(
    val recording: Recording,
    val report: SleepReport,
    /** From the ring's own sleep log, which arrives with the next sync. */
    val night: Night?,
    /** Newest first. */
    val earlier: List<Pair<Recording, SleepReport>>,
)

class RecordingViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = application as WearableApp
    private val dao = app.recordings.dao

    val all = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val running = dao.observeRunning().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val live = app.recordings.live

    fun start(
        kind: RecordingKind,
        length: Duration,
        oxygenEvery: Duration?,
    ) {
        viewModelScope.launch { app.recordings.start(kind, length, oxygenEvery) }
    }

    fun stop() = app.recordings.stop()

    /** Follows the everyday readings too, because the ring's sleep log comes after the recording. */
    fun sleepReport(id: Long): Flow<LoadedReport> =
        combine(
            dao.observe(id).filterNotNull().distinctUntilChangedBy { it.copy(note = "") },
            app.dao.observeLatest(Metric.SLEEP_STAGE),
        ) { recording, _ ->
            val until = recording.endedAt ?: recording.plannedUntil
            val stages = app.dao.readings(Metric.SLEEP_STAGE, recording.startedAt, until)
            val earlier =
                dao
                    .earlier(RecordingKind.SLEEP, recording.startedAt, EARLIER_SHOWN)
                    .map { it to sleepReport(it, dao.minutes(it.id)) }
            LoadedReport(
                recording,
                sleepReport(recording, dao.minutes(id)),
                nightIn(stages, recording.startedAt until until),
                earlier,
            )
        }.flowOn(Dispatchers.Default)

    fun setNote(
        id: Long,
        note: String,
    ) {
        viewModelScope.launch { dao.setNote(id, note) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }

    suspend fun sharePdf(loaded: LoadedReport): Intent {
        // The note may have changed since the report was loaded.
        val recording = dao.find(loaded.recording.id) ?: loaded.recording
        return app.shareFile("sleep-recording-${day(recording)}.pdf", "application/pdf") { output ->
            writePdf(app, loaded.copy(recording = recording), output)
        }
    }

    suspend fun shareCsv(recording: Recording): Intent {
        val minutes = dao.minutes(recording.id)
        return app.shareFile("recording-${day(recording)}.csv", "text/csv") { writeCsv(minutes, ZoneId.systemDefault(), it) }
    }

    private fun day(recording: Recording) = Instant.ofEpochSecond(recording.startedAt).atZone(ZoneId.systemDefault()).toLocalDate()

    private companion object {
        const val EARLIER_SHOWN = 5
    }
}
