package io.github.seanlmccullough.localwearable.ui.recording

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.debug.shareFile
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.energy.estimator
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.nightIn
import io.github.seanlmccullough.localwearable.recording.Activity
import io.github.seanlmccullough.localwearable.recording.ExerciseReport
import io.github.seanlmccullough.localwearable.recording.Recording
import io.github.seanlmccullough.localwearable.recording.RecordingKind
import io.github.seanlmccullough.localwearable.recording.Sample
import io.github.seanlmccullough.localwearable.recording.SleepReport
import io.github.seanlmccullough.localwearable.recording.exerciseReport
import io.github.seanlmccullough.localwearable.recording.maximumHeartRate
import io.github.seanlmccullough.localwearable.recording.samples
import io.github.seanlmccullough.localwearable.recording.sleepReport
import io.github.seanlmccullough.localwearable.recording.summarised
import io.github.seanlmccullough.localwearable.recording.writeCsv
import io.github.seanlmccullough.localwearable.recording.writePdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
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

data class LoadedExercise(
    val recording: Recording,
    val report: ExerciseReport,
    /** Null until the ring's step log arrives with the next sync. */
    val steps: Int?,
    /** Active energy in the person's unit. Null without a profile. */
    val energy: Pair<EnergyUnit, Int>?,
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

    fun startExercise(
        activity: Activity,
        longest: Duration,
    ) {
        viewModelScope.launch { app.recordings.start(RecordingKind.EXERCISE, longest, oxygenEvery = null, activity.name) }
    }

    /** The person's estimated maximum heart rate. Null without a profile. */
    val maximumHeartRate =
        app.dao
            .observeProfile()
            .map { it?.maximumHeartRate(LocalDate.now().year) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun stop() = app.recordings.stop()

    private suspend fun ringLog(recording: Recording): List<Sample> =
        app.dao
            .readings(Metric.HEART_RATE, recording.startedAt, recording.endedAt ?: recording.plannedUntil)
            .map { Sample(it.at, it.value) }

    /** Follows the last sync too, because steps come after the recording. */
    fun exerciseReport(id: Long): Flow<LoadedExercise> =
        combine(
            dao.observe(id).filterNotNull().distinctUntilChangedBy { it.copy(note = "") },
            app.dao.observeProfile(),
            app.dao
                .observeRing()
                .map { it?.lastSyncedAt ?: 0 }
                .distinctUntilChanged(),
        ) { recording, profile, syncedAt ->
            val minutes = dao.minutes(id)
            val year = Instant.ofEpochSecond(recording.startedAt).atZone(ZoneId.systemDefault()).year
            val report = exerciseReport(recording, minutes, profile?.maximumHeartRate(year), ringLog(recording))
            val (from, until) = report.span
            val steps = app.dao.readings(Metric.STEPS, from / 60 * 60, until)
            val energy =
                profile?.let {
                    val everyMinute =
                        (summarised(minutes.samples(Metric.HEART_RATE), 60) + report.ringHeartRate)
                            .sortedBy { (at, _) -> at }
                            .map { (at, bpm) -> Reading(recording.ring, Metric.HEART_RATE, at, bpm) }
                    val kcal =
                        app.dao
                            .estimator(it, until)
                            .activeByMinute(everyMinute, steps)
                            .values
                            .sum()
                    it.unit to it.unit.fromKcal(kcal)
                }
            LoadedExercise(recording, report, steps.sumOf { it.value }.takeIf { count -> count > 0 || syncedAt >= until }, energy)
        }.flowOn(Dispatchers.Default)

    /** Follows the everyday readings too, because the ring's own log comes after the recording. */
    fun sleepReport(id: Long): Flow<LoadedReport> =
        combine(
            dao.observe(id).filterNotNull().distinctUntilChangedBy { it.copy(note = "") },
            app.dao.observeLatest(Metric.SLEEP_STAGE),
            app.dao.observeLatest(Metric.HEART_RATE),
        ) { recording, _, _ ->
            val until = recording.endedAt ?: recording.plannedUntil
            val stages = app.dao.readings(Metric.SLEEP_STAGE, recording.startedAt, until)
            val earlier =
                dao
                    .earlier(RecordingKind.SLEEP, recording.startedAt, EARLIER_SHOWN)
                    .map { it to sleepReport(it, dao.minutes(it.id)) }
            LoadedReport(
                recording,
                sleepReport(recording, dao.minutes(id), ringLog(recording)),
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
        viewModelScope.launch {
            val recording = dao.find(id) ?: return@launch
            dao.delete(id)
            if (recording.isInHealth) app.health.tryDelete(recording, app.log::add)
        }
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
