package io.github.seanlmccullough.localwearable.ui

import android.app.Application
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.os.RemoteException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Range
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.debug.DebugReport
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.energy.estimator
import io.github.seanlmccullough.localwearable.health.HealthWorker
import io.github.seanlmccullough.localwearable.overview.DAYS_COMPARED
import io.github.seanlmccullough.localwearable.overview.Insight
import io.github.seanlmccullough.localwearable.overview.overviewOf
import io.github.seanlmccullough.localwearable.sync.MeasureWorker
import io.github.seanlmccullough.localwearable.sync.RingWorker
import io.github.seanlmccullough.localwearable.sync.SyncStatus
import io.github.seanlmccullough.localwearable.sync.SyncWorker
import io.github.seanlmccullough.localwearable.sync.syncStatus
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
import io.github.seanlmccullough.localwearable.widget.ReadingsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes

/** Progress of something the user asked the ring to do. */
data class Task(
    val running: Boolean = false,
    val error: String? = null,
)

data class Today(
    val ring: Ring?,
    val heartRate: Reading?,
    val heartRateRange: Range?,
    /** Null if the ring hasn't been worn yet today, or hasn't synced since. */
    val steps: Int?,
    /** The last few, newest first. */
    val recentOxygen: List<Reading>,
    /** Null without a ring. */
    val sync: SyncStatus?,
    val measure: Task,
    /** Null without a profile. */
    val energy: EnergyToday? = null,
    val overview: List<Insight> = emptyList(),
    /** While this is so, the ring can't be used for anything else. */
    val isRecording: Boolean = false,
    /** When the person paused the ring, in UTC epoch seconds. Null if they haven't. */
    val pausedSince: Long? = null,
)

/** Energy used since midnight, in [unit]. */
data class EnergyToday(
    val unit: EnergyUnit,
    val resting: Int,
    /** Null if the ring hasn't been worn yet today. */
    val active: Int?,
)

class TodayViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val dao = (application as WearableApp).dao
    private val recordings = (application as WearableApp).recordings

    private val everyMinute =
        flow {
            while (true) {
                emit(Instant.now())
                delay(1.minutes)
            }
        }

    /** Moves on at midnight and when the time zone changes. */
    private val startOfDay =
        everyMinute.map { LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond() }.distinctUntilChanged()

    private fun task(name: String) =
        WorkManager
            .getInstance(getApplication())
            .getWorkInfosForUniqueWorkFlow(name)
            .map { works ->
                val work = works.firstOrNull() ?: return@map Task()
                val error = work.outputData.getString(RingWorker.ERROR)
                Task(running = !work.state.isFinished, error = error.takeIf { work.state == WorkInfo.State.FAILED })
            }

    private val backgroundSync =
        WorkManager
            .getInstance(application)
            .getWorkInfosForUniqueWorkFlow(SyncWorker.PERIODIC)
            .map { it.firstOrNull() }

    /** Follows the clock, so a sync turns late without anything else changing. */
    private val syncStatus =
        combine(dao.observeRing(), task(SyncWorker.NOW), backgroundSync, everyMinute) { ring, manual, background, now ->
            ring?.let {
                syncStatus(
                    it,
                    isSyncing = manual.running || background?.state == WorkInfo.State.RUNNING,
                    nextAt =
                        background
                            ?.takeIf { work -> work.state == WorkInfo.State.ENQUEUED }
                            ?.nextScheduleTimeMillis
                            ?.takeIf { millis -> millis != Long.MAX_VALUE }
                            ?.div(1000),
                    now = now.epochSecond,
                )
            }
        }

    private val tasks = combine(syncStatus, task(MeasureWorker.NOW), ::Pair)

    private val latest =
        combine(dao.observeLatest(Metric.HEART_RATE), dao.observeNewest(Metric.BLOOD_OXYGEN, OXYGEN_SHOWN), ::Pair)

    private fun energySince(midnight: Long) =
        combine(
            dao.observeProfile(),
            dao.observeReadings(Metric.HEART_RATE, midnight, Long.MAX_VALUE),
            dao.observeReadings(Metric.STEPS, midnight, Long.MAX_VALUE),
            dao.observeReadings(Metric.SLEEP_STAGE, midnight, Long.MAX_VALUE),
            everyMinute,
        ) { profile, heartRate, steps, sleep, now ->
            if (profile == null) return@combine null
            val estimator = dao.estimator(profile, until = now.epochSecond)
            val resting = estimator.restingPerMinute * (now.epochSecond - midnight) / 60
            val wasWorn = heartRate.isNotEmpty() || steps.isNotEmpty()
            val active = if (wasWorn) estimator.activeByMinute(heartRate, steps, sleep).values.sum() else null
            EnergyToday(profile.unit, profile.unit.fromKcal(resting), active?.let(profile.unit::fromKcal))
        }

    /** Compares the day starting at [midnight] with the days before it. */
    private fun overviewAt(midnight: Long): Flow<List<Insight>> {
        val from = midnight - Duration.ofDays(DAYS_COMPARED + 1).seconds
        return combine(
            dao.observeReadings(Metric.HEART_RATE, from, Long.MAX_VALUE),
            dao.observeReadings(Metric.STEPS, from, Long.MAX_VALUE),
            dao.observeReadings(Metric.SLEEP_STAGE, from, Long.MAX_VALUE),
            everyMinute.distinctUntilChangedBy { it.epochSecond / 600 },
        ) { heartRate, steps, sleep, now -> overviewOf(now, ZoneId.systemDefault(), heartRate, steps, sleep) }
            .flowOn(Dispatchers.Default)
    }

    /** Null until the first read from storage. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val today =
        startOfDay
            .flatMapLatest { since ->
                combine(
                    dao.observeRing(),
                    latest,
                    dao.observeRange(Metric.HEART_RATE, since),
                    dao.observeTotal(Metric.STEPS, since),
                    tasks,
                ) { ring, (heartRate, recentOxygen), range, steps, (sync, measure) ->
                    val wasWorn = range != null || steps > 0
                    Today(ring, heartRate, range, steps.takeIf { wasWorn }, recentOxygen, sync, measure)
                }.combine(energySince(since)) { today, energy -> today.copy(energy = energy) }
                    .combine(overviewAt(since)) { today, overview -> today.copy(overview = overview) }
                    .combine(recordings.dao.observeRunning()) { today, running -> today.copy(isRecording = running != null) }
                    .combine(dao.observePausedSince()) { today, since -> today.copy(pausedSince = since) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val battery =
        dao
            .observeBattery(Instant.now().epochSecond - Duration.ofDays(30).seconds)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // Restoring a backup on a new phone brings back the ring, but not the schedule.
        viewModelScope.launch { if (dao.ring() != null) SyncWorker.schedule(application) }
        viewModelScope.launch { recordings.resume() }
    }

    fun pair(
        address: String,
        name: String,
    ) {
        viewModelScope.launch {
            dao.pair(address, name)
            SyncWorker.schedule(getApplication())
            sync()
        }
    }

    fun choose(finish: RingFinish) {
        viewModelScope.launch { dao.ring()?.let { dao.setFinish(it.id, finish) } }
    }

    /** Syncs straight away, because that is when the ring gets the setting. */
    fun setHeartRateEvery(minutes: Int) {
        viewModelScope.launch {
            dao.ring()?.let { dao.setHeartRateEvery(it.id, minutes) }
            sync()
        }
    }

    /** From now on, what the ring logs is someone else's. */
    fun pauseRing() {
        viewModelScope.launch { dao.ring()?.let { dao.pause(it.id, Instant.now().epochSecond) } }
    }

    fun resumeRing() {
        viewModelScope.launch {
            dao.ring()?.let { dao.resume(it.id, Instant.now().epochSecond) }
            sync()
        }
    }

    /** Also ends Android's pairing, so the ring isn't kept reachable for nothing. */
    @Suppress("DEPRECATION") // The replacement needs Android 13.
    fun removeRing() {
        viewModelScope.launch {
            val ring = dao.ring() ?: return@launch
            dao.remove(ring)
            getApplication<WearableApp>().alerts.forget()
            ReadingsWidget.refresh(getApplication())
            removeFromHealth()
            val companions = getApplication<Application>().getSystemService(CompanionDeviceManager::class.java)
            companions.associations.filter { it.equals(ring.address, ignoreCase = true) }.forEach(companions::disassociate)
        }
    }

    /** Records there don't say which ring they came from, so clear ours and share the rest again. */
    private suspend fun removeFromHealth() {
        val app = getApplication<WearableApp>()
        if (app.health.shared().isEmpty()) return
        try {
            app.health.deleteEverythingWeShared()
        } catch (e: IOException) {
            app.log.add("Couldn't clear Health Connect: ${e.message}")
        } catch (e: RemoteException) {
            app.log.add("Couldn't clear Health Connect: ${e.message}")
        }
        dao.queueEverythingForHealth()
        HealthWorker.enqueue(app)
    }

    fun sync() = SyncWorker.syncNow(getApplication())

    fun measure() = MeasureWorker.measureNow(getApplication())

    suspend fun shareLogIntent(): Intent = DebugReport.shareIntent(getApplication())

    private companion object {
        const val OXYGEN_SHOWN = 5
    }
}
